package io.github.diskria.achievetodo.qol

import com.llamalad7.mixinextras.injector.ModifyExpressionValue
import com.llamalad7.mixinextras.injector.ModifyReturnValue
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod
import com.llamalad7.mixinextras.injector.wrapoperation.Operation
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation
import com.llamalad7.mixinextras.sugar.Local
import com.mojang.blaze3d.platform.InputConstants
import com.mojang.blaze3d.platform.cursor.CursorTypes
import com.mojang.renderpearl.api.pipeline.RenderPipeline
import io.github.diskria.achievetodo.AchieveToDoMod
import io.github.diskria.achievetodo.extensions.*
import io.github.diskria.achievetodo.qol.AdvancementsScreenTexture.ReusablePixel
import io.github.diskria.achievetodo.qol.AdvancementsScreenTexture.Tree
import io.github.diskria.achievetodo.qol.AdvancementsScreenTexture.Widget
import io.github.diskria.achievetodo.qol.AdvancementsScreenTexture.Window
import io.github.diskria.achievetodo.utils.*
import io.github.diskria.lapis.annotations.*
import net.minecraft.ChatFormatting
import net.minecraft.advancements.*
import net.minecraft.client.data.models.model.TextureMapping
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.screens.advancements.AdvancementTab
import net.minecraft.client.gui.screens.advancements.AdvancementTabType.*
import net.minecraft.client.gui.screens.advancements.AdvancementWidget
import net.minecraft.client.gui.screens.advancements.AdvancementsScreen
import net.minecraft.client.input.CharacterEvent
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.client.input.PreeditEvent
import net.minecraft.client.multiplayer.ClientAdvancements
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.core.component.DataComponents
import net.minecraft.locale.Language
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.util.ARGB
import net.minecraft.util.CommonColors
import net.minecraft.util.FormattedCharSequence
import net.minecraft.world.item.CreativeModeTab
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.block.Blocks
import org.objectweb.asm.Opcodes
import org.spongepowered.asm.mixin.injection.At
import javax.lang.model.element.Modifier.FINAL
import javax.lang.model.element.Modifier.PRIVATE
import kotlin.jvm.optionals.getOrNull

private val SEARCH_TITLE = Component.translatable("gui.recipebook.search_hint")

enum class AdvancementsSearchMode(
    val title: Component,
    val icon: List<String>,
    val usesVirtualTab: Boolean,
    val requiresQuery: Boolean,
) {
    GRID(
        title = Component.literal("Grid"),
        icon = listOf(
            "###..###",
            "#.####.#",
            "###..###",
            ".#....#.",
            ".#....#.",
            "###..###",
            "#.####.#",
            "###..###",
        ),
        usesVirtualTab = true,
        requiresQuery = true,
    ),
    TREE(
        title = Component.literal("Tree"),
        icon = listOf(
            ".....###",
            "...###.#",
            "#..#.###",
            "####....",
            "####....",
            "#..#.###",
            "...###.#",
            ".....###",
        ),
        usesVirtualTab = false,
        requiresQuery = true,
    ),
    CRITERIA(
        title = Component.literal("Criteria"),
        icon = listOf(
            ".######.",
            "#......#",
            "#.####.#",
            "#......#",
            "#......#",
            "#.####.#",
            "#......#",
            ".######.",
        ),
        usesVirtualTab = true,
        requiresQuery = false,
    );

    companion object {
        val DEFAULT = GRID
        const val ICON_SIZE = 8
    }
}

@KMixin<AdvancementsScreen>(Side.Client)
abstract class SearchableAdvancementsScreen(@Origin private val screen: AdvancementsScreen) {

    @Extension
    val searchQuery: String get() = editText?.value.orEmpty()

    @Extension
    var activeSearchMode: AdvancementsSearchMode? = null
        set(value) {
            if (field == value) return
            field = value
            if (value != null) {
                screen.stopFlashing()
            }
            refreshSearch()
        }

    private val boxX get() = screen.rightPos - Tree.HORIZONTAL_MARGIN + Tree.BORDER_SIZE - SearchTexture.Box.WIDTH
    private val boxY get() = topPos + Window.BEVEL_SIZE + (Window.HEADER_HEIGHT - SearchTexture.Box.HEIGHT) / 2
    private val modeButtonsX get() = forEachModeButton { _, _, _ -> }
    private val displayTextCache = mutableMapOf<DisplayInfo, String>()

    private var lastLanguage = Language.getInstance()
    private var editText: EditBox? = null

    @Extension
    fun refreshSearch(force: Boolean = false) {
        when (activeSearchMode) {
            AdvancementsSearchMode.GRID -> screen.searchInGridMode(searchQuery, force)
            AdvancementsSearchMode.TREE -> screen.searchInTreeMode(searchQuery)
            AdvancementsSearchMode.CRITERIA -> {}
            null -> {}
        }
    }

    @Extension
    fun repositionSearch(width: Int, height: Int) {
        val editText = editText ?: return
        val currentText = editText.value
        screen.init(width, height)
        this.editText?.value = currentText
        refreshSearch(force = true)
    }

    @Extension
    fun initSearchFocus() {
        editText?.let { screen.setInitialFocus(it) }
    }

    @Extension
    fun feedCharToSearch(event: CharacterEvent): Boolean {
        val editText = editText ?: return false
        val oldText = editText.value
        val consumed = editText.charTyped(event)
        val newText = editText.value
        if (consumed && newText != oldText) {
            processSearch(newText)
        }
        return consumed
    }

    @Extension
    fun feedPreeditToSearch(event: PreeditEvent?): Boolean = editText?.preeditUpdated(event) == true

    @Extension
    fun isSearchInputCaptured(): Boolean = editText?.capturesInput() == true

    @Extension
    fun displayTextMatches(info: DisplayInfo, candidate: String): Boolean {
        val cachedText = displayTextCache.getOrPut(info) {
            listOfNotNull(
                info.title.string,
                info.description.string,
                info.icon[DataComponents.ITEM_NAME]?.string,
                info.icon[DataComponents.CUSTOM_NAME]?.string,
                info.icon[DataComponents.WRITTEN_BOOK_CONTENT]?.title?.raw,
            ).joinToString("\n")
        }
        return cachedText.contains(candidate, ignoreCase = true)
    }

    @Extension
    fun isTabLurking(tab: AdvancementTab): Boolean {
        val mode = activeSearchMode ?: return false
        if (mode.usesVirtualTab) {
            return true
        }
        if (mode == AdvancementsSearchMode.TREE) {
            return searchQuery.isNotEmpty() && screen.countTreeSearchResultsIn(tab.rootAdvancement.id) == 0
        }
        return false
    }

    @WrapMethod(method = ["init"])
    fun attachEditText(op: Op<Unit>) {
        op()
        val cursorWidth = 6
        editText = EditBox(
            /* font = */ screen.font,
            /* x = */ 0,
            /* y = */ 0,
            /* width = */ SearchTexture.Box.WIDTH - EDIT_TEXT_PADDING * 2 - cursorWidth,
            /* height = */ screen.font.lineHeight,
            /* narration = */ SEARCH_TITLE,
        ).apply {
            isBordered = false
            @Suppress("UsePropertyAccessSyntax") setMaxLength(50)
            setTextColor(CommonColors.WHITE)
            setInvertHighlightedTextColor(false)
        }.also {
            screen.addWidget(it)
        }
    }

    @WrapOperation(
        method = ["extractRenderState"],
        at = [At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/screens/advancements/AdvancementsScreen;extractTooltips(Lnet/minecraft/client/gui/GuiGraphicsExtractor;II)V"
        )]
    )
    context(
        @Local(argsOnly = true, name = ["a"]) deltaTicks: Float,
    )
    fun extractSearch(
        screen: AdvancementsScreen,
        graphics: GuiGraphicsExtractor,
        mouseX: Int, mouseY: Int,
        op: Op<Unit>
    ) {
        graphics.blit(
            RenderPipelines.GUI_TEXTURED,
            SearchTexture.ID,
            boxX, boxY,
            SearchTexture.Box.U.toFloat(), SearchTexture.Box.V.toFloat(),
            SearchTexture.Box.WIDTH, SearchTexture.Box.HEIGHT,
            SearchTexture.WIDTH, SearchTexture.HEIGHT,
        )
        editText?.apply {
            x = boxX + EDIT_TEXT_PADDING
            y = boxY + EDIT_TEXT_PADDING
            extractRenderState(graphics, mouseX, mouseY, deltaTicks)
        }
        extractModeButtons(graphics, mouseX, mouseY)
        op(screen, graphics, mouseX, mouseY)
    }

    @WrapOperation(
        method = ["extractWindow"],
        at = [At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;text(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;IIIZ)V"
        )]
    )
    fun fitTabNameTitle(
        graphics: GuiGraphicsExtractor,
        font: Font,
        text: Component,
        left: Int, top: Int,
        color: Int,
        dropShadow: Boolean,
        op: Op<Unit>
    ) {
        val right = modeButtonsX - MODE_BUTTONS_LEFT_MARGIN
        val bottom = top + font.lineHeight
        graphics.enableScissor(left, top, right, bottom)
        op(graphics, font, text, left, top, color, dropShadow)
        graphics.disableScissor()
    }

    @WrapMethod(method = ["mouseClicked"])
    fun activateSearchOnClick(event: MouseButtonEvent, doubleClick: Boolean, op: Op<Boolean>): Boolean {
        val editText = editText
        if (editText?.mouseClicked(event, doubleClick) == true) {
            if (activeSearchMode == null && editText.value.isNotEmpty()) {
                activeSearchMode = preferredSearchMode
            }
            return true
        }
        forEachModeButton { mode, buttonX, buttonY ->
            if (isHoveringModeButton(event.x.toInt(), event.y.toInt(), buttonX, buttonY)) {
                preferredSearchMode = mode
                val canActivate = !mode.requiresQuery || searchQuery.isNotEmpty()
                activeSearchMode = if (activeSearchMode == mode || !canActivate) null else mode
                return true
            }
        }
        return op(event, doubleClick)
    }

    @WrapMethod(method = ["keyPressed"])
    fun feedKeyToSearch(event: KeyEvent, op: Operation<Boolean>): Boolean {
        val editText = editText ?: return op(event)
        if (InputConstants.isKeyDown(InputConstants.KEY_F3)) return op(event)
        val oldText = editText.value
        val consumed = editText.keyPressed(event)
        val newText = editText.value
        if (consumed && newText != oldText) {
            processSearch(newText)
        }
        return consumed || editText.capturesInput() && !event.isEscape || op(event)
    }

    @WrapOperation(
        method = ["mouseClicked"],
        at = [At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/ClientAdvancements;setSelectedTab(Lnet/minecraft/advancements/AdvancementHolder;Z)V"
        )]
    )
    fun exitSearchOnTabSwitch(
        clientAdvancements: ClientAdvancements,
        selectedTab: AdvancementHolder,
        tellServer: Boolean,
        op: Op<Unit>
    ) {
        if (activeSearchMode?.usesVirtualTab == true) {
            activeSearchMode = null
        }
        op(clientAdvancements, selectedTab, tellServer)
    }

    @WrapMethod(method = ["extractWindow"])
    fun insertBehindWindowStratum(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, op: Op<Unit>) {
        graphics.nextStratum()
        op(graphics, mouseX, mouseY)
    }

    @Extension
    fun renderBehindWindow(graphics: GuiGraphicsExtractor, block: () -> Unit) {
        val steppedBack = graphics.previousStratum()
        try {
            block()
        } finally {
            if (steppedBack) {
                graphics.nextStratum()
            }
        }
    }

    @WrapMethod(method = ["tick"])
    fun onLanguageChanged(op: Op<Unit>) {
        op()
        val currentLanguage = Language.getInstance()
        if (lastLanguage !== currentLanguage) {
            displayTextCache.clear()
            refreshSearch(force = true)
            lastLanguage = currentLanguage
        }
    }

    private fun extractModeButtons(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        val selectedMode = activeSearchMode ?: preferredSearchMode
        forEachModeButton { mode, buttonX, buttonY ->
            val isActive = mode == activeSearchMode
            val isSelected = mode == selectedMode
            val pixel = if (isActive) ReusablePixel.GOLD else ReusablePixel.SHADOW
            val offsetY = if (isSelected) -1 else 0
            mode.icon.forEachIndexed { dy, row ->
                row.forEachIndexed { dx, ch ->
                    if (ch == '#') {
                        pixel.draw(graphics, buttonX + dx, buttonY + dy + offsetY)
                    }
                }
            }
            if (isSelected) {
                (0 until AdvancementsSearchMode.ICON_SIZE).forEach { dx ->
                    pixel.draw(graphics, buttonX + dx, buttonY + AdvancementsSearchMode.ICON_SIZE)
                }
            }
            if (isHoveringModeButton(mouseX, mouseY, buttonX, buttonY)) {
                graphics.requestCursor(CursorTypes.POINTING_HAND)
                graphics.setTooltipForNextFrame(screen.font, mode.title, mouseX, mouseY)
            }
        }
    }

    private inline fun forEachModeButton(block: (mode: AdvancementsSearchMode, x: Int, y: Int) -> Unit): Int {
        var buttonX = boxX - MODE_BUTTONS_RIGHT_MARGIN
        val buttonY = boxY + (SearchTexture.Box.HEIGHT - AdvancementsSearchMode.ICON_SIZE) / 2
        AdvancementsSearchMode.entries.reversed().forEachIndexed { index, mode ->
            if (index > 0) buttonX -= MODE_BUTTONS_SPACING
            buttonX -= AdvancementsSearchMode.ICON_SIZE
            block(mode, buttonX, buttonY)
        }
        return buttonX
    }

    private fun isHoveringModeButton(mouseX: Int, mouseY: Int, x: Int, y: Int): Boolean =
        mouseX in x..<(x + AdvancementsSearchMode.ICON_SIZE) && mouseY in y..<(y + AdvancementsSearchMode.ICON_SIZE)

    private fun processSearch(query: String) {
        activeSearchMode = when {
            query.isNotEmpty() -> activeSearchMode ?: preferredSearchMode
            activeSearchMode?.requiresQuery == false -> activeSearchMode
            else -> null
        }
        refreshSearch()
    }

    @KShadow(PRIVATE)
    abstract val topPos: Int

    private object SearchTexture {

        val ID = CreativeModeTab.createTextureLocation("item_search")
        const val WIDTH = 256
        const val HEIGHT = 256

        object Box {
            const val U = 80
            const val V = 4
            const val WIDTH = 90
            const val HEIGHT = 12
            const val BORDER_SIZE = 1
        }
    }

    companion object {
        private const val EDIT_TEXT_PADDING = SearchTexture.Box.BORDER_SIZE + 1
        private const val MODE_BUTTONS_LEFT_MARGIN = Tree.HORIZONTAL_MARGIN
        private const val MODE_BUTTONS_SPACING = 6
        private const val MODE_BUTTONS_RIGHT_MARGIN = Tree.HORIZONTAL_MARGIN

        private var preferredSearchMode = AdvancementsSearchMode.DEFAULT
    }
}

@KMixin<AdvancementTab>(Side.Client)
abstract class LurkingAdvancementTab(@Origin private val tab: AdvancementTab) {

    private val lurkOffset by lazy {
        when (tab.type) {
            LEFT -> LURK_SHIFT to 0
            ABOVE -> 0 to LURK_SHIFT
            RIGHT -> -LURK_SHIFT to 0
            BELOW -> 0 to -LURK_SHIFT
        }
    }
    private val isLurking get() = tab.screen.isTabLurking(tab)

    private var isTabHovered = false
    private var isTabSelected = false

    @WrapMethod(method = ["isMouseOver"])
    fun detectTabHovered(leftPos: Int, topPos: Int, mouseX: Double, mouseY: Double, op: Op<Boolean>): Boolean {
        if (isTabHovered || isTabSelected || !isLurking) {
            return op(leftPos, topPos, mouseX, mouseY).also { isTabHovered = it }
        }
        val isOutsideWindow = when (tab.type) {
            LEFT -> mouseX < leftPos
            ABOVE -> mouseY < topPos
            RIGHT -> mouseX >= tab.screen.rightPos
            BELOW -> mouseY >= tab.screen.bottomPos
        }
        if (!isOutsideWindow) {
            isTabHovered = false
            return false
        }
        val (dx, dy) = lurkOffset
        return op(leftPos + dx, topPos + dy, mouseX, mouseY).also { isTabHovered = it }
    }

    @WrapMethod(method = ["extractTab"])
    fun lurkTab(
        graphics: GuiGraphicsExtractor,
        leftPos: Int, topPos: Int,
        mouseX: Int, mouseY: Int,
        selected: Boolean,
        op: Op<Unit>
    ) {
        isTabSelected = selected
        if (isTabHovered || isTabSelected || !isLurking) {
            return op(graphics, leftPos, topPos, mouseX, mouseY, selected)
        }
        tab.screen.renderBehindWindow(graphics) {
            graphics.spriteTempAlpha = LURK_ALPHA
            graphics.spriteTempTint = ARGB.colorFromFloat(1f, LURK_TINT, LURK_TINT, LURK_TINT)
            try {
                val (dx, dy) = lurkOffset
                op(graphics, leftPos + dx, topPos + dy, Int.MIN_VALUE, Int.MIN_VALUE, false)
            } finally {
                graphics.spriteTempAlpha = null
                graphics.spriteTempTint = null
            }
        }
    }

    @WrapMethod(method = ["extractIcon"])
    fun lurkTabIcon(graphics: GuiGraphicsExtractor, leftPos: Int, topPos: Int, op: Op<Unit>) {
        if (!isLurking) {
            return op(graphics, leftPos, topPos)
        }
        if (isTabHovered || isTabSelected) {
            graphics.itemTempAlpha = LURK_ALPHA
            graphics.itemTempTint = ARGB.colorFromFloat(1f, LURK_TINT, LURK_TINT, LURK_TINT)
            try {
                op(graphics, leftPos, topPos)
            } finally {
                graphics.itemTempAlpha = null
                graphics.itemTempTint = null
            }
        } else {
            tab.screen.renderBehindWindow(graphics) {
                graphics.itemTempAlpha = LURK_ALPHA
                graphics.itemTempTint = ARGB.colorFromFloat(1f, LURK_TINT, LURK_TINT, LURK_TINT)
                try {
                    val (dx, dy) = lurkOffset
                    op(graphics, leftPos + dx, topPos + dy)
                } finally {
                    graphics.itemTempAlpha = null
                    graphics.itemTempTint = null
                }
            }
        }
    }

    companion object {
        private const val LURK_SHIFT = 8
        private const val LURK_ALPHA = 0.5f
        private const val LURK_TINT = 0.8f
    }
}

@KMixin<AdvancementsScreen>(Side.Client)
abstract class AdvancementsSearchGridMode(@Origin private val screen: AdvancementsScreen) {

    private val rootNode by lazy {
        val holder = buildTechnicalAdvancement(ROOT_ADVANCEMENT_ID) {
            rootDisplay(
                /* icon = */ Items.STONE,
                /* title = */ SEARCH_TITLE,
                /* description = */ Component.empty(),
                /* background = */ TextureMapping.getBlockTexture(Blocks.STONE).sprite(),
                /* frame = */ AdvancementType.TASK,
                /* showToast = */ false,
                /* announceChat = */ false,
                /* hidden = */ true,
            )
        }
        AdvancementNode(holder, null)
    }

    private val virtualTab = requireNotNull(AdvancementTab.create(screen.minecraft, screen, 0, rootNode))
    private val searchResults = mutableListOf<SearchResult>()
    private var lastSearchedQuery: String? = null

    private var resultsColumns = 0
    private var resultsOffsetX = 0

    @Extension
    fun resolveGridSearchResultClickListener(tab: AdvancementTab): AdvancementClickListener? {
        if (tab.isGridSearchResults) {
            return { id ->
                if (screen.startFlashing(id, AdvancementFlashingMode.FRAME)) {
                    screen.activeSearchMode = null
                    virtualTab.resetHovered()
                }
            }
        }
        return null
    }

    @Extension
    fun searchInGridMode(query: String, force: Boolean = false) {
        if (!force && query == lastSearchedQuery) return
        lastSearchedQuery = query
        searchResults.clear()
        if (query.isEmpty()) {
            virtualTab.resetContents()
            return
        }
        searchResults.addAll(
            advancements.searchCandidates().mapNotNull { (node, display, progress) ->
                if (!screen.displayTextMatches(display, query)) return@mapNotNull null
                SearchResult(node.holder(), display, progress)
            }.sortedWith(
                compareBy<SearchResult> { it.progress.isDone }
                    .thenByDescending { (it.progress.percent * 10).toInt() }
                    .thenBy { result ->
                        if (result.holder.value.isRoot) Int.MIN_VALUE
                        else TYPE_ORDER.indexOf(result.display.type).takeIf { it != -1 } ?: Int.MAX_VALUE
                    }
                    .thenBy { it.holder.id }
            )
        )
        refreshGridSearchResults()
    }

    @WrapMethod(method = ["extractRenderState"])
    fun updateGridBounds(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, deltaTicks: Float, op: Op<Unit>) {
        if (screen.activeSearchMode == AdvancementsSearchMode.GRID) {
            val treeWidth = screen.treeWidth
            val columnsCount = treeWidth / Widget.FRAME_ITEM_MAX_SIZE
            val rowWidth = Widget.FRAME_ITEM_MAX_SIZE * columnsCount
            val offsetX = (treeWidth - rowWidth - Widget.FRAME_X_OFFSET) / 2
            if (resultsColumns != columnsCount || resultsOffsetX != offsetX) {
                resultsColumns = columnsCount
                resultsOffsetX = offsetX
                refreshGridSearchResults()
            }
        }
        op(graphics, mouseX, mouseY, deltaTicks)
    }

    @ModifyExpressionValue(
        method = [
            "extractRenderState",
            "extractInside",
            "extractWindow",
            "extractTooltips",
            "tick",
            "mouseScrolled",
            "mouseDragged",
        ],
        at = [At(
            value = "FIELD",
            target = "Lnet/minecraft/client/gui/screens/advancements/AdvancementsScreen;selectedTab:Lnet/minecraft/client/gui/screens/advancements/AdvancementTab;",
            opcode = Opcodes.GETFIELD
        )]
    )
    fun replaceCurrentTab(original: AdvancementTab?) =
        if (screen.activeSearchMode == AdvancementsSearchMode.GRID) virtualTab else original

    private fun refreshGridSearchResults() {
        virtualTab.resetContents()
        if (searchResults.isEmpty()) return
        virtualTab.setScroll(resultsOffsetX.toDouble(), Tree.PADDING.toDouble())
        virtualTab.markCentered()
        var parentNode = rootNode
        var x = 0
        var y = 0
        searchResults.forEach { result ->
            val originalAdvancement = result.holder.value
            val childHolder = buildTechnicalAdvancement(result.holder.id) {
                parent(parentNode.holder())
                display(result.display)
                rewards(originalAdvancement.rewards)
                originalAdvancement.criteria.forEach { (name, criterion) -> addCriterion(name, criterion) }
                requirements(originalAdvancement.requirements)
            }
            val childNode = parentNode.child(childHolder) { setLocation(x.toFloat(), y.toFloat()) }
            virtualTab.addWidget(childNode) { setProgress(result.progress) }
            if (x == resultsColumns - 1) {
                parentNode = rootNode
                x = 0
                y++
            } else {
                parentNode = childNode
                x++
            }
        }
    }

    @KShadow(PRIVATE, FINAL)
    abstract val advancements: ClientAdvancements

    @KShadow(PRIVATE)
    abstract val selectedTab: AdvancementTab?

    private class SearchResult(
        val holder: AdvancementHolder,
        val display: DisplayInfo,
        val progress: AdvancementProgress,
    )

    companion object {
        val ROOT_ADVANCEMENT_ID = AchieveToDoMod.getIdentifier("advancements_search/root")
        private val TYPE_ORDER = listOf(AdvancementType.TASK, AdvancementType.GOAL, AdvancementType.CHALLENGE)
    }
}

@KMixin<AdvancementTab>(Side.Client)
abstract class AdvancementGridSearchResultsTab {

    @WrapWithCondition(
        method = ["extractContents"],
        at = [At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blit(Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIFFIIII)V"
        )]
    )
    fun AdvancementTab.hideBackground(
        graphics: GuiGraphicsExtractor,
        renderPipeline: RenderPipeline,
        texture: Identifier,
        x: Int, y: Int,
        u: Float, v: Float,
        width: Int, height: Int,
        textureWidth: Int, textureHeight: Int,
    ) = !isGridSearchResults

    @WrapWithCondition(
        method = ["extractContents"],
        at = [At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/screens/advancements/AdvancementWidget;extractConnectivity(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIZ)V"
        )]
    )
    fun AdvancementTab.hideConnectivity(
        widget: AdvancementWidget,
        graphics: GuiGraphicsExtractor,
        treeX: Int, treeY: Int,
        isBorderPass: Boolean,
    ) = !isGridSearchResults
}

val AdvancementTab.isGridSearchResults get() = rootAdvancement.id == AdvancementsSearchGridMode.ROOT_ADVANCEMENT_ID

@KMixin<AdvancementsScreen>(Side.Client)
abstract class AdvancementsSearchTreeMode(@Origin private val screen: AdvancementsScreen) {

    private val searchResults = mutableMapOf<Identifier, MutableSet<Identifier>>()
    private val pathResults = mutableMapOf<Identifier, MutableSet<Identifier>>()

    @Extension
    fun searchInTreeMode(query: String) {
        searchResults.clear()
        pathResults.clear()
        if (query.isEmpty()) return
        advancements.searchCandidates().forEach { (node, display, _) ->
            if (!screen.displayTextMatches(display, query)) return@forEach
            val tabId = node.root().holder().id
            val matchedId = node.holder().id
            searchResults.getOrPut(tabId) { mutableSetOf() }.add(matchedId)
            val tabPaths = pathResults.getOrPut(tabId) { mutableSetOf() }
            var current: AdvancementNode? = node
            while (current != null) {
                if (!tabPaths.add(current.holder().id)) break
                current = current.parent()
            }
        }
    }

    @Extension
    fun countTreeSearchResultsIn(tabId: Identifier): Int =
        searchResults[tabId]?.size ?: 0

    @Extension
    fun isTreeSearchResult(tabId: Identifier, advancementId: Identifier): Boolean =
        searchResults[tabId]?.contains(advancementId) == true

    @Extension
    fun leadsToTreeSearchResult(tabId: Identifier, advancementId: Identifier): Boolean =
        pathResults[tabId]?.contains(advancementId) == true

    @KShadow(PRIVATE, FINAL)
    abstract val advancements: ClientAdvancements

    @KShadow(PRIVATE, FINAL)
    abstract val tabs: Map<AdvancementHolder, AdvancementTab>
}

@KMixin<AdvancementTab>(Side.Client)
abstract class AdvancementsSearchTreeModeTab {
    @ModifyReturnValue(method = ["getTitle"], at = [At("RETURN")])
    fun AdvancementTab.attachFoundCount(original: Component): Component {
        if (screen.activeSearchMode != AdvancementsSearchMode.TREE) return original
        val foundCountStr = screen.countTreeSearchResultsIn(rootAdvancement.id).takeIf { it > 0 } ?: "-"
        val prefix = Component.literal("($foundCountStr) ").withColor(DARK_GOLD_COLOR).withStyle(ChatFormatting.BOLD)
        return Component.empty().append(prefix).append(original)
    }
}

@KMixin<AdvancementWidget>(Side.Client)
abstract class AdvancementsSearchTreeModeWidget(@Origin val widget: AdvancementWidget) {

    @Extension
    val isGoldenPath: Boolean
        get() {
            val tab = widget.tab ?: return false
            return tab.screen.leadsToTreeSearchResult(tab.rootAdvancement.id, widget.advancement.id)
        }

    private val isInTreeMode get() = widget.tab?.screen?.activeSearchMode == AdvancementsSearchMode.TREE

    private val isHidden: Boolean
        get() {
            if (!isInTreeMode || widget.isFogHint) return false
            val tab = widget.tab ?: return false
            return !tab.screen.isTreeSearchResult(tab.rootAdvancement.id, widget.advancement.id)
        }

    @WrapWithCondition(
        method = ["extractRenderState"],
        at = [At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blitSprite(Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIII)V"
        )]
    )
    fun hideFrame(
        graphics: GuiGraphicsExtractor,
        renderPipeline: RenderPipeline,
        texture: Identifier,
        x: Int, y: Int,
        width: Int, height: Int,
    ) = !isHidden

    @WrapMethod(method = ["isMouseOver"])
    fun ignoreMouse(offsetX: Int, offsetY: Int, mouseX: Int, mouseY: Int, op: Op<Boolean>) =
        !isHidden && op(offsetX, offsetY, mouseX, mouseY)

    @WrapOperation(
        method = ["extractRenderState"],
        at = [At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;fakeItem(Lnet/minecraft/world/item/ItemStack;II)V"
        )]
    )
    fun fadeItem(graphics: GuiGraphicsExtractor, itemStack: ItemStack, itemX: Int, itemY: Int, op: Op<Unit>) {
        if (!isHidden) {
            return op(graphics, itemStack, itemX, itemY)
        }
        graphics.itemTempAlpha = 0.5f
        try {
            op(graphics, itemStack, itemX, itemY)
        } finally {
            graphics.itemTempAlpha = null
        }
    }

    @WrapOperation(
        method = ["extractConnectivity"],
        at = [At(value = "INVOKE", target = "Ljava/util/List;iterator()Ljava/util/Iterator;")]
    )
    fun bringGoldenPathsToFront(children: List<AdvancementWidget>, op: Op<Iterator<AdvancementWidget>>) =
        op(if (isInTreeMode) children.sortedBy { it.isGoldenPath } else children)

    @WrapOperation(
        method = ["extractConnectivity"],
        at = [At("INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;horizontalLine(IIII)V")]
    )
    context(
        @Local(argsOnly = true, name = ["background"]) isBorderPass: Boolean,
    )
    fun drawHorizontalGoldenPath(graphics: GuiGraphicsExtractor, x0: Int, x1: Int, y: Int, color: Int, op: Op<Unit>) {
        val finalColor = if (isInTreeMode && !widget.isFogHint && !isBorderPass && isGoldenPath) {
            GOLDEN_PATH_COLOR
        } else {
            color
        }
        op(graphics, x0, x1, y, finalColor)
    }

    @WrapOperation(
        method = ["extractConnectivity"],
        at = [At("INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;verticalLine(IIII)V")]
    )
    context(
        @Local(argsOnly = true, name = ["background"]) isBorderPass: Boolean,
    )
    fun drawVerticalGoldenPath(graphics: GuiGraphicsExtractor, x: Int, y0: Int, y1: Int, color: Int, op: Op<Unit>) {
        val finalColor = if (isInTreeMode && !widget.isFogHint && !isBorderPass && isGoldenPath) {
            GOLDEN_PATH_COLOR
        } else {
            color
        }
        op(graphics, x, y0, y1, finalColor)
    }

    @WrapMethod(method = ["extractMultilineText"])
    fun highlightFoundMultilineText(
        graphics: GuiGraphicsExtractor,
        lines: List<FormattedCharSequence>,
        x: Int, y: Int,
        color: Int,
        op: Op<Unit>,
    ) {
        val tab = widget.tab
        if (!isInTreeMode || tab == null) {
            return op(graphics, lines, x, y, color)
        }
        val query = tab.screen.searchQuery
        val fullText = StringBuilder()
        val charMap = mutableListOf<Pair<Int, Int>?>()
        lines.forEachIndexed { lineIndex, line ->
            if (lineIndex > 0) {
                val lastChar = fullText.lastOrNull()
                if (lastChar != null && !lastChar.isWhitespace()) {
                    fullText.append(' ')
                    charMap.add(null)
                }
            }
            var codePointIndex = 0
            line.accept { _, _, codePoint ->
                val start = fullText.length
                fullText.appendCodePoint(codePoint)
                val end = fullText.length
                (start until end).forEach { _ ->
                    charMap.add(lineIndex to codePointIndex)
                }
                codePointIndex++
                true
            }
        }
        val text = fullText.toString()
        val highlightedPerLine = Array(lines.size) { mutableSetOf<Int>() }
        var searchIndex = 0
        while (searchIndex < text.length) {
            val matchStart = text.indexOf(query, searchIndex, ignoreCase = true)
            if (matchStart == -1) break
            val matchEnd = matchStart + query.length
            (matchStart until matchEnd).forEach { k ->
                val mapping = charMap.getOrNull(k)
                if (mapping != null) {
                    highlightedPerLine[mapping.first].add(mapping.second)
                }
            }
            searchIndex = matchStart + maxOf(1, query.length)
        }
        if (highlightedPerLine.all { it.isEmpty() }) {
            return op(graphics, lines, x, y, color)
        }
        val newLines = lines.mapIndexed { lineIndex, originalLine ->
            val highlighted = highlightedPerLine[lineIndex]
            if (highlighted.isEmpty()) {
                originalLine
            } else {
                FormattedCharSequence { sink ->
                    var codePointIndex = 0
                    originalLine.accept { index, style, codePoint ->
                        val finalStyle = if (codePointIndex in highlighted) {
                            style.withColor(GOLDEN_PATH_COLOR).withUnderlined(true)
                        } else {
                            style
                        }
                        codePointIndex++
                        sink.accept(index, finalStyle, codePoint)
                    }
                }
            }
        }
        op(graphics, newLines, x, y, color)
    }

    companion object {
        private const val GOLDEN_PATH_COLOR = 0xFFDBA213.toInt()
    }
}

private const val DARK_GOLD_COLOR = 0xFFB98F2C.toInt()

private fun ClientAdvancements.searchCandidates(): Sequence<AdvancementSearchCandidate> =
    tree().nodes().asSequence().mapNotNull { node ->
        val holder = node.holder()
        if (holder.isAbility) return@mapNotNull null
        val display = holder.value.display.getOrNull() ?: return@mapNotNull null
        val progress = progress()[node.holder()] ?: return@mapNotNull null
        if (display.hidden && !progress.isDone) return@mapNotNull null
        AdvancementSearchCandidate(node, display, progress)
    }

data class AdvancementSearchCandidate(
    val node: AdvancementNode,
    val display: DisplayInfo,
    val progress: AdvancementProgress,
)
