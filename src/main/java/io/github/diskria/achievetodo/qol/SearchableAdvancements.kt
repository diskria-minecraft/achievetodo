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
import net.minecraft.network.chat.CommonComponents
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.util.ARGB
import net.minecraft.util.CommonColors
import net.minecraft.util.FormattedCharSequence
import net.minecraft.world.item.CreativeModeTab
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.ItemStackTemplate
import net.minecraft.world.item.Items
import net.minecraft.world.level.block.Blocks
import org.objectweb.asm.Opcodes
import org.spongepowered.asm.mixin.injection.At
import javax.lang.model.element.Modifier.FINAL
import javax.lang.model.element.Modifier.PRIVATE

private val SEARCH_TITLE = Component.translatable("gui.recipebook.search_hint")

enum class AdvancementsActionButton(val icon: List<String>) {
    DICE_ROLL(
        icon = listOf(
            "########",
            "#......#",
            "#...##.#",
            "#...##.#",
            "#.##...#",
            "#.##...#",
            "#......#",
            "########",
        ),
    );

    val title = Component.translatable("advancements_search.action.${name.lowercase()}")

    companion object {
        val RTL_ORDER = entries.reversed()
    }
}

enum class AdvancementsSearchMode(val icon: List<String>, val usesVirtualTab: Boolean, val requiresQuery: Boolean) {
    GRID(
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

    val title = Component.translatable("advancements_search.mode.${name.lowercase()}")

    companion object {
        val RTL_ORDER = entries.reversed()
        val DEFAULT = TREE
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

    private val boxX get() = screen.treeRight + Tree.BORDER_SIZE - SearchTexture.Box.WIDTH
    private val boxY get() = windowTop + Window.BEVEL_SIZE + (Window.HEADER_HEIGHT - SearchTexture.Box.HEIGHT) / 2
    private val buttonY get() = boxY + (SearchTexture.Box.HEIGHT - BUTTON_ICON_SIZE) / 2
    private val allButtonsX get() = forEachActionButton(forEachModeButton { _, _, _ -> }) { _, _, _ -> }
    private val advancementTextCache = mutableMapOf<DisplayInfo, String>()
    private val requirementTextCache = mutableMapOf<RequirementDisplayInfo, String>()

    private var lastLanguage = Language.getInstance()
    private var editText: EditBox? = null

    @Extension
    fun repositionSearch(width: Int, height: Int) {
        val queryToRestore = editText?.value ?: return
        screen.init(width, height)
        editText?.value = queryToRestore
        refreshSearch()
    }

    @Extension
    fun focusSearch() {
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
    fun clearSearchQuery() {
        editText?.value = ""
        refreshSearch()
    }

    @Extension
    fun advancementTextMatches(display: DisplayInfo, candidate: String): Boolean =
        advancementTextCache.matchesCached(display, candidate) {
            buildString {
                appendLine(display.title.string)
                appendLine(display.description.string)
                appendLine(display.icon.extractSearchableText())
            }
        }

    @Extension
    fun requirementTextMatches(display: RequirementDisplayInfo, candidate: String): Boolean =
        requirementTextCache.matchesCached(display, candidate) {
            val conditions = when (display) {
                is RequirementDisplayInfo.Single -> listOf(display)
                is RequirementDisplayInfo.AnyOf -> display.conditions
            }
            buildString {
                conditions.forEach { (_, displayName, icon) ->
                    appendLine(displayName.string)
                    icon?.extractSearchableText()?.let(::appendLine)
                }
            }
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
        extractHeaderButtons(graphics, mouseX, mouseY)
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
        x: Int, y: Int,
        color: Int,
        dropShadow: Boolean,
        op: Op<Unit>
    ) {
        val mode = activeSearchMode
        val finalText = when {
            mode == null || !mode.usesVirtualTab -> text
            !mode.requiresQuery && searchQuery.isEmpty() -> mode.title
            else -> SEARCH_TITLE
        }
        val right = allButtonsX - BUTTONS_LEFT_MARGIN
        if (x + font.width(finalText) <= right) {
            return op(graphics, font, finalText, x, y, color, dropShadow)
        }
        val coloredText = if (finalText.style.color == null) finalText.copy().withColor(color) else finalText
        graphics.withTextDropShadow(dropShadow) {
            val top = y - 1
            val bottom = top + font.lineHeight
            graphics.textRenderer().acceptScrollingWithDefaultCenter(coloredText, x, right, top, bottom)
        }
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
        val mouseX = event.x.toInt()
        val mouseY = event.y.toInt()
        val modesLeftX = forEachModeButton { mode, buttonX, buttonY ->
            if (isHoveringButton(mouseX, mouseY, buttonX, buttonY)) {
                preferredSearchMode = mode
                val canActivate = !mode.requiresQuery || searchQuery.isNotEmpty()
                activeSearchMode = if (activeSearchMode == mode || !canActivate) null else mode
                return true
            }
        }
        forEachActionButton(modesLeftX) { action, buttonX, buttonY ->
            if (isHoveringButton(mouseX, mouseY, buttonX, buttonY)) {
                onActionClick(action)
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
        graphics.withPreviousStratum(block)
    }

    @WrapMethod(method = ["tick"])
    fun onLanguageChanged(op: Op<Unit>) {
        op()
        val currentLanguage = Language.getInstance()
        if (lastLanguage !== currentLanguage) {
            advancementTextCache.clear()
            requirementTextCache.clear()
            refreshSearch()
            lastLanguage = currentLanguage
        }
    }

    @WrapOperation(
        method = ["extractInside"],
        at = [At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;centeredText(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;III)V",
            ordinal = 0
        )]
    )
    fun setNothingFoundLabel(
        graphics: GuiGraphicsExtractor,
        font: Font,
        text: Component,
        left: Int, top: Int,
        color: Int,
        op: Op<Unit>
    ) {
        if (searchQuery.isEmpty()) {
            return op(graphics, font, text, left, top, color)
        }
        val left = screen.treeLeft + Tree.PADDING
        val right = screen.treeRight - Tree.PADDING
        val bottom = top + font.lineHeight
        graphics.textRenderer().acceptScrollingWithDefaultCenter(
            Component.translatable("advancements_search.nothing_found", searchQuery),
            left, right,
            top, bottom,
        )
    }

    @WrapOperation(
        method = ["extractInside"],
        at = [At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;centeredText(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;III)V",
            ordinal = 1
        )]
    )
    fun setConfusedLabel(
        graphics: GuiGraphicsExtractor,
        font: Font,
        text: Component,
        x: Int, y: Int,
        color: Int,
        op: Op<Unit>
    ) {
        val finalText = when {
            searchQuery.isEmpty() -> text
            searchQuery.length.isEven() -> CONFUSED_EVEN_LABEL
            else -> CONFUSED_ODD_LABEL
        }
        op(graphics, font, finalText, x, y, color)
    }

    private fun refreshSearch() {
        when (activeSearchMode ?: return) {
            AdvancementsSearchMode.GRID -> screen.searchInGridMode(searchQuery)
            AdvancementsSearchMode.TREE -> screen.searchInTreeMode(searchQuery)
            AdvancementsSearchMode.CRITERIA -> screen.searchInCriteriaMode()
        }
    }

    private fun extractHeaderButtons(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        val selectedMode = activeSearchMode ?: preferredSearchMode

        val modesLeftX = forEachModeButton { mode, buttonX, buttonY ->
            val isActive = mode == activeSearchMode
            val isSelected = mode == selectedMode
            val pixel = if (isActive) ReusablePixel.GOLD else ReusablePixel.SHADOW
            val offsetY = if (isSelected) -1 else 0
            drawPixelIcon(graphics, mode.icon, buttonX, buttonY, pixel, offsetY)
            if (isSelected) {
                (0 until BUTTON_ICON_SIZE).forEach { dx ->
                    pixel.draw(graphics, buttonX + dx, buttonY + BUTTON_ICON_SIZE)
                }
            }
            if (isHoveringButton(mouseX, mouseY, buttonX, buttonY)) {
                graphics.requestCursor(CursorTypes.POINTING_HAND)
                graphics.setTooltipForNextFrame(screen.font, mode.title, mouseX, mouseY)
            }
        }
        val separatorX = modesLeftX - ACTIONS_SEPARATOR_SPACING - ACTIONS_SEPARATOR_WIDTH
        val separatorHeight = 2
        val separatorStartY = buttonY + (BUTTON_ICON_SIZE - separatorHeight) / 2
        (0 until separatorHeight).forEach { dy ->
            ReusablePixel.HIGHLIGHT.draw(graphics, separatorX, separatorStartY + dy)
        }
        forEachActionButton(modesLeftX) { action, buttonX, buttonY ->
            val isHovered = isHoveringButton(mouseX, mouseY, buttonX, buttonY)
            val pixel = if (isHovered) ReusablePixel.GOLD else ReusablePixel.SHADOW
            drawPixelIcon(graphics, action.icon, buttonX, buttonY, pixel)
            if (isHovered) {
                graphics.requestCursor(CursorTypes.POINTING_HAND)
                graphics.setTooltipForNextFrame(screen.font, action.title, mouseX, mouseY)
            }
        }
    }

    private fun drawPixelIcon(
        graphics: GuiGraphicsExtractor,
        icon: List<String>,
        x: Int, y: Int,
        pixel: ReusablePixel,
        offsetY: Int = 0,
    ) {
        icon.forEachIndexed { dy, row ->
            row.forEachIndexed { dx, char ->
                if (char == '#') {
                    pixel.draw(graphics, x + dx, y + dy + offsetY)
                }
            }
        }
    }

    private inline fun forEachModeButton(block: (mode: AdvancementsSearchMode, x: Int, y: Int) -> Unit): Int {
        var buttonX = boxX - BUTTONS_RIGHT_MARGIN
        AdvancementsSearchMode.RTL_ORDER.forEachIndexed { index, mode ->
            if (index > 0) buttonX -= BUTTONS_SPACING
            buttonX -= BUTTON_ICON_SIZE
            block(mode, buttonX, buttonY)
        }
        return buttonX
    }

    private inline fun forEachActionButton(
        modesLeftX: Int,
        block: (action: AdvancementsActionButton, x: Int, y: Int) -> Unit,
    ): Int {
        val separatorX = modesLeftX - ACTIONS_SEPARATOR_SPACING - ACTIONS_SEPARATOR_WIDTH
        var buttonX = separatorX - ACTIONS_SEPARATOR_SPACING
        AdvancementsActionButton.RTL_ORDER.forEachIndexed { index, action ->
            if (index > 0) buttonX -= BUTTONS_SPACING
            buttonX -= BUTTON_ICON_SIZE
            block(action, buttonX, buttonY)
        }
        return buttonX
    }

    private fun isHoveringButton(mouseX: Int, mouseY: Int, x: Int, y: Int): Boolean =
        mouseX in x..<(x + BUTTON_ICON_SIZE) && mouseY in y..<(y + BUTTON_ICON_SIZE)

    private fun onActionClick(action: AdvancementsActionButton) {
        when (action) {
            AdvancementsActionButton.DICE_ROLL -> {
                val candidates = advancements.searchCandidates()
                    .filterNot { it.node.isRoot || it.node.isProgressible || it.progress.isDone }
                    .toList()
                val target = candidates.randomOrNull() ?: return
                screen.activeSearchMode = null
                screen.startFlashing(target.id, AdvancementFlashingMode.FRAME)
            }
        }
    }

    private fun processSearch(query: String) {
        activeSearchMode = when {
            query.isNotEmpty() -> activeSearchMode ?: preferredSearchMode
            activeSearchMode?.requiresQuery == false -> activeSearchMode
            else -> null
        }
        refreshSearch()
    }

    private fun <K : Any> MutableMap<K, String>.matchesCached(key: K, candidate: String, text: () -> String): Boolean =
        getOrPut(key, text).contains(candidate, ignoreCase = true)

    private fun ItemStackTemplate.extractSearchableText() = buildString {
        this@extractSearchableText[DataComponents.ITEM_NAME]?.string?.let(::appendLine)
        this@extractSearchableText[DataComponents.CUSTOM_NAME]?.string?.let(::appendLine)
        this@extractSearchableText[DataComponents.WRITTEN_BOOK_CONTENT]?.title?.raw?.let(::appendLine)
    }

    @KShadow(PRIVATE, FINAL)
    abstract val advancements: ClientAdvancements

    @MappingName("topPos")
    @KShadow(PRIVATE)
    abstract val windowTop: Int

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
        private const val BUTTONS_LEFT_MARGIN = Tree.HORIZONTAL_MARGIN
        private const val BUTTONS_RIGHT_MARGIN = Tree.HORIZONTAL_MARGIN
        private const val BUTTONS_SPACING = 6
        private const val BUTTON_ICON_SIZE = 8
        private const val ACTIONS_SEPARATOR_SPACING = 4
        private const val ACTIONS_SEPARATOR_WIDTH = 1

        private val CONFUSED_EVEN_LABEL = Component.literal(":/")
        private val CONFUSED_ODD_LABEL = Component.literal(":\\")

        private var preferredSearchMode = AdvancementsSearchMode.DEFAULT
    }
}

@KMixin<AdvancementsScreen>(Side.Client)
abstract class AdvancementsSearchGridModeScreen(@Origin private val screen: AdvancementsScreen) {

    private val virtualTabRoot by lazy {
        val holder = buildTechnicalAdvancement(AdvancementsSearchGridModeTab.VIRTUAL_TAB_ID) {
            rootDisplay(
                /* icon = */ Items.STONE,
                /* title = */ Component.empty(),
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

    private val virtualTab = requireNotNull(AdvancementTab.create(screen.minecraft, screen, 0, virtualTabRoot))
    private val searchResults = mutableListOf<AdvancementSearchCandidate>()

    private var gridColumns = 0
    private var gridHorizontalMargin = 0

    @Extension
    fun resolveGridSearchResultClickListener(tab: AdvancementTab): AdvancementClickListener? {
        if (!tab.isGridSearchResults) {
            return null
        }
        return { clickedId ->
            if (screen.startFlashing(clickedId, AdvancementFlashingMode.FRAME)) {
                screen.activeSearchMode = null
                virtualTab.resetHovered()
            }
        }
    }

    @Extension
    fun searchInGridMode(query: String) {
        searchResults.clear()
        if (query.isEmpty()) {
            virtualTab.resetContents()
            return
        }
        val trimmedQuery = query.trim()
        advancements.searchCandidates().filterTo(searchResults) { (id, _, display) ->
            id.toString() == trimmedQuery || screen.advancementTextMatches(display, query)
        }
        searchResults.sortWith(
            compareBy<AdvancementSearchCandidate> { it.progress.isDone }
                .thenByDescending { (it.progress.percent * 10).toInt() }
                .thenBy { (_, node, display) ->
                    if (node.holder().value.isRoot) Int.MIN_VALUE
                    else TYPE_ORDER.indexOf(display.type).takeIf { it != -1 } ?: Int.MAX_VALUE
                }
                .thenBy { (id) -> id }
        )
        updateGrid()
    }

    @WrapMethod(method = ["extractRenderState"])
    fun updateGridBounds(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, deltaTicks: Float, op: Op<Unit>) {
        if (screen.activeSearchMode == AdvancementsSearchMode.GRID) {
            val treeWidth = screen.treeWidth
            val columnsCount = treeWidth / Widget.FRAME_ITEM_MAX_SIZE
            val rowWidth = Widget.FRAME_ITEM_MAX_SIZE * columnsCount
            val offsetX = (treeWidth - rowWidth - Widget.FRAME_X_OFFSET) / 2
            if (gridColumns != columnsCount || gridHorizontalMargin != offsetX) {
                gridColumns = columnsCount
                gridHorizontalMargin = offsetX
                updateGrid()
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
    fun AdvancementsScreen.showVirtualTab(original: AdvancementTab?) = when {
        activeSearchMode != AdvancementsSearchMode.GRID -> original
        searchResults.isEmpty() -> null
        else -> virtualTab
    }

    private fun updateGrid() {
        virtualTab.resetContents()
        if (searchResults.isEmpty()) return
        virtualTab.setScroll(gridHorizontalMargin.toDouble(), Tree.PADDING.toDouble())
        virtualTab.markCentered()
        var parentNode = virtualTabRoot
        var x = 0
        var y = 0
        searchResults.forEach { (id, node, display, progress) ->
            val originalAdvancement = node.holder().value
            val childHolder = buildTechnicalAdvancement(id) {
                parent(parentNode.holder())
                display(display)
                rewards(originalAdvancement.rewards)
                originalAdvancement.criteria.forEach { (name, criterion) -> addCriterion(name, criterion) }
                requirements(originalAdvancement.requirements)
            }
            val childNode = parentNode.child(childHolder) { setLocation(x.toFloat(), y.toFloat()) }
            virtualTab.addWidget(childNode) { setProgress(progress) }
            if (x == gridColumns - 1) {
                parentNode = virtualTabRoot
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

    companion object {
        private val TYPE_ORDER = listOf(AdvancementType.TASK, AdvancementType.GOAL, AdvancementType.CHALLENGE)
    }
}

@KMixin<AdvancementTab>(Side.Client)
abstract class AdvancementsSearchGridModeTab(@Origin val tab: AdvancementTab) {

    @Extension
    val isGridSearchResults: Boolean get() = tab.rootAdvancement.id == VIRTUAL_TAB_ID

    @WrapWithCondition(
        method = ["extractContents"],
        at = [At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blit(Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIFFIIII)V"
        )]
    )
    fun hideBackground(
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
    fun hideConnectivity(
        widget: AdvancementWidget,
        graphics: GuiGraphicsExtractor,
        treeLeft: Int, treeTop: Int,
        isBorderPass: Boolean,
    ) = !isGridSearchResults

    companion object {
        val VIRTUAL_TAB_ID = AchieveToDoMod.getIdentifier("advancements_search/root")
    }
}

@KMixin<AdvancementsScreen>(Side.Client)
abstract class AdvancementsSearchTreeModeScreen(@Origin private val screen: AdvancementsScreen) {

    private val searchResults = mutableMapOf<Identifier, MutableSet<Identifier>>()
    private val pathResults = mutableMapOf<Identifier, MutableSet<Identifier>>()

    @Extension
    fun searchInTreeMode(query: String) {
        searchResults.clear()
        pathResults.clear()
        if (query.isEmpty()) return
        val trimmedQuery = query.trim()
        advancements.searchCandidates().filter { (id, _, display) ->
            id.toString() == trimmedQuery || screen.advancementTextMatches(display, query)
        }.forEach { (id, node) ->
            val tabId = node.root().holder().id
            searchResults.getOrPut(tabId) { mutableSetOf() }.add(id)
            val tabPaths = pathResults.getOrPut(tabId) { mutableSetOf() }
            node.parents.all { tabPaths.add(it.holder().id) }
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
        val prefix = Component.literal(foundCountStr.toString()).wrapInParentheses()
            .append(CommonComponents.SPACE)
            .withColor(DARK_GOLD_COLOR).withStyle(ChatFormatting.BOLD)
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

    private val isSearchResult: Boolean
        get() = widget.tab?.screen?.activeSearchMode == AdvancementsSearchMode.TREE && !widget.isFogHint

    private val isHidden: Boolean
        get() {
            if (!isSearchResult) return false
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
        op(if (isSearchResult) children.sortedBy { it.isGoldenPath } else children)

    @WrapOperation(
        method = ["extractConnectivity"],
        at = [At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;horizontalLine(IIII)V")]
    )
    context(
        @Local(argsOnly = true, name = ["background"]) isBorderPass: Boolean,
    )
    fun drawHorizontalGoldenPath(graphics: GuiGraphicsExtractor, x0: Int, x1: Int, y: Int, color: Int, op: Op<Unit>) {
        val finalColor = if (isSearchResult && !isBorderPass && isGoldenPath) GOLDEN_PATH_COLOR else color
        op(graphics, x0, x1, y, finalColor)
    }

    @WrapOperation(
        method = ["extractConnectivity"],
        at = [At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;verticalLine(IIII)V")]
    )
    context(
        @Local(argsOnly = true, name = ["background"]) isBorderPass: Boolean,
    )
    fun drawVerticalGoldenPath(graphics: GuiGraphicsExtractor, x: Int, y0: Int, y1: Int, color: Int, op: Op<Unit>) {
        val finalColor = if (isSearchResult && !isBorderPass && isGoldenPath) GOLDEN_PATH_COLOR else color
        op(graphics, x, y0, y1, finalColor)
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
    fun detectTabHovered(windowLeft: Int, windowTop: Int, mouseX: Double, mouseY: Double, op: Op<Boolean>): Boolean {
        if (isTabHovered || isTabSelected || !isLurking) {
            return op(windowLeft, windowTop, mouseX, mouseY).also { isTabHovered = it }
        }
        val isOutsideWindow = when (tab.type) {
            LEFT -> mouseX < windowLeft
            ABOVE -> mouseY < windowTop
            RIGHT -> mouseX >= tab.screen.windowRight
            BELOW -> mouseY >= tab.screen.windowBottom
        }
        if (!isOutsideWindow) {
            isTabHovered = false
            return false
        }
        val (dx, dy) = lurkOffset
        return op(windowLeft + dx, windowTop + dy, mouseX, mouseY).also { isTabHovered = it }
    }

    @WrapMethod(method = ["extractTab"])
    fun lurkTab(
        graphics: GuiGraphicsExtractor,
        windowLeft: Int, windowTop: Int,
        mouseX: Int, mouseY: Int,
        selected: Boolean,
        op: Op<Unit>
    ) {
        isTabSelected = selected
        if (isTabHovered || isTabSelected || !isLurking) {
            return op(graphics, windowLeft, windowTop, mouseX, mouseY, selected)
        }
        tab.screen.renderBehindWindow(graphics) {
            graphics.spriteTempAlpha = LURK_ALPHA
            graphics.spriteTempTint = ARGB.colorFromFloat(1f, LURK_TINT, LURK_TINT, LURK_TINT)
            try {
                val (dx, dy) = lurkOffset
                op(graphics, windowLeft + dx, windowTop + dy, Int.MIN_VALUE, Int.MIN_VALUE, false)
            } finally {
                graphics.spriteTempAlpha = null
                graphics.spriteTempTint = null
            }
        }
    }

    @WrapMethod(method = ["extractIcon"])
    fun lurkTabIcon(graphics: GuiGraphicsExtractor, windowLeft: Int, windowTop: Int, op: Op<Unit>) {
        if (!isLurking) {
            return op(graphics, windowLeft, windowTop)
        }
        if (isTabHovered || isTabSelected) {
            graphics.itemTempAlpha = LURK_ALPHA
            graphics.itemTempTint = ARGB.colorFromFloat(1f, LURK_TINT, LURK_TINT, LURK_TINT)
            try {
                op(graphics, windowLeft, windowTop)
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
                    op(graphics, windowLeft + dx, windowTop + dy)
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
abstract class AdvancementsSearchCriteriaModeScreen(@Origin val screen: AdvancementsScreen) {

    private var candidates = emptyList<AdvancementSearchCandidate>()
    private var selectedCandidateIndex: Int? = null

    private val searchResults = mutableListOf<AdvancementSearchCandidate>()
    private var selectedSearchResultIndex: Int? = null

    private val widgetsCache = mutableMapOf<Identifier, AdvancementWidget>()

    @Extension
    fun resolveOpenCriteriaClickListener(node: AdvancementNode): AdvancementClickListener? {
        if (!node.isProgressible || node.isAbility) {
            return null
        }
        return { clickedId ->
            screen.clearSearchQuery()
            screen.activeSearchMode = AdvancementsSearchMode.CRITERIA
            selectedCandidateIndex = candidates.indexOfFirstOrNull { (id) -> id == clickedId }
        }
    }

    @Extension
    fun searchInCriteriaMode() {
        updateResults()
    }

    @WrapMethod(method = ["onAdvancementsUpdated"])
    fun updateCandidates(op: Op<Unit>) {
        op()
        widgetsCache.clear()
        val idToRestore = selectedCandidateIndex?.let { candidates.getOrNull(it) }?.id
        candidates = advancements.searchCandidates().filter { it.node.isProgressible }.toList()
        selectedCandidateIndex = when {
            candidates.isEmpty() -> null
            idToRestore != null -> candidates.indexOfFirstOrNull { (id) -> id == idToRestore } ?: 0
            else -> 0
        }
        updateResults()
    }

    @WrapMethod(method = ["extractInside"])
    fun AdvancementsScreen.extractCriteriaGui(graphics: GuiGraphicsExtractor, op: Op<Unit>) {
        if (activeSearchMode != AdvancementsSearchMode.CRITERIA) {
            return op(graphics)
        }
        val (entries, selectedIndex) = if (searchQuery.isNotEmpty()) {
            searchResults to selectedSearchResultIndex
        } else {
            candidates to selectedCandidateIndex
        }
        if (entries.isEmpty()) return op(graphics)
        val selected = entries.getOrNull(selectedIndex ?: return) ?: return
        val centerWidget = getWidgetFor(selected)

    }

    @ModifyExpressionValue(
        method = [
            "extractRenderState",
            "extractWindow",
            "extractTooltips",
            "extractInside",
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
    fun AdvancementsScreen.pretendTabUnselected(original: AdvancementTab?): AdvancementTab? =
        if (activeSearchMode == AdvancementsSearchMode.CRITERIA) null else original

    private fun updateResults() {
        val idToRestore = selectedSearchResultIndex?.let { searchResults.getOrNull(it) }?.id
        searchResults.clear()
        val query = screen.searchQuery
        if (query.isEmpty()) {
            selectedSearchResultIndex = null
            return
        }
        candidates.filterTo(searchResults) { (_, node) ->
            node.requirementDisplays.any { display -> screen.requirementTextMatches(display, query) }
        }
        selectedSearchResultIndex = when {
            searchResults.isEmpty() -> null
            idToRestore != null -> searchResults.indexOfFirstOrNull { (id) -> id == idToRestore } ?: 0
            else -> 0
        }
    }

    private fun getWidgetFor(entry: AdvancementSearchCandidate) = widgetsCache.getOrPut(entry.id) {
        requireNotNull(AdvancementWidget.createWidget(screen.minecraft, entry.node)).apply {
            setProgress(entry.progress)
        }
    }

    @KShadow(PRIVATE, FINAL)
    abstract val advancements: ClientAdvancements
}

@KMixin<AdvancementWidget>(Side.Client)
abstract class AdvancementWidgetTooltipHighlighter {
    @WrapMethod(method = ["extractMultilineText"])
    fun AdvancementWidget.highlightFoundSearchQuery(
        graphics: GuiGraphicsExtractor,
        lines: List<FormattedCharSequence>,
        x: Int, y: Int,
        color: Int,
        op: Op<Unit>,
    ) {
        val screen = tab?.screen
        val mode = screen?.activeSearchMode
        if (mode == null || mode == AdvancementsSearchMode.CRITERIA) {
            return op(graphics, lines, x, y, color)
        }
        val query = screen.searchQuery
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
}

private fun ClientAdvancements.searchCandidates(): Sequence<AdvancementSearchCandidate> =
    tree().nodes().asSequence().mapNotNull { node ->
        val display = node.visibleDisplay ?: return@mapNotNull null
        if (node.isAbility) return@mapNotNull null
        val id = node.holder().id
        val progress = getProgressFor(id) ?: return@mapNotNull null
        if (display.hidden && !progress.isDone) return@mapNotNull null
        AdvancementSearchCandidate(id, node, display, progress)
    }

private data class AdvancementSearchCandidate(
    val id: Identifier,
    val node: AdvancementNode,
    val display: DisplayInfo,
    val progress: AdvancementProgress,
)

private const val DARK_GOLD_COLOR = 0xFFB98F2C.toInt()
private const val GOLDEN_PATH_COLOR = 0xFFDBA213.toInt()
