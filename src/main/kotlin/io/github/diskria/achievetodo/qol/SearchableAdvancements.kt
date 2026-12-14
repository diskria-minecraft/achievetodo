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
import io.github.diskria.achievetodo.ModLang
import io.github.diskria.achievetodo.VanillaLang
import io.github.diskria.achievetodo.extensions.*
import io.github.diskria.achievetodo.qol.AdvancementsScreenTexture.ReusablePixel
import io.github.diskria.achievetodo.qol.AdvancementsScreenTexture.Tree
import io.github.diskria.achievetodo.qol.AdvancementsScreenTexture.Widget
import io.github.diskria.achievetodo.qol.AdvancementsScreenTexture.Window
import io.github.diskria.achievetodo.utils.*
import io.github.diskria.lapis.annotations.*
import net.minecraft.ChatFormatting
import net.minecraft.advancements.*
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.GuiPipeline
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
import net.minecraft.locale.Language
import net.minecraft.network.chat.CommonComponents
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.util.ARGB
import net.minecraft.util.CommonColors
import net.minecraft.util.FormattedCharSequence
import net.minecraft.world.item.CreativeModeTab
import net.minecraft.world.item.ItemStack
import org.objectweb.asm.Opcodes
import org.spongepowered.asm.mixin.injection.At
import javax.lang.model.element.Modifier.FINAL
import javax.lang.model.element.Modifier.PRIVATE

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

    val displayName = context(this) { ModLang.advancementsAction() }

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

    val displayName = context(this) { ModLang.advancementsSearchMode() }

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
    private val buttonsX get() = forEachActionButton(forEachModeButton { _, _, _ -> }) { _, _, _ -> }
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
                appendLine(display.icon.create().hoverName.string)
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
                    icon?.create()?.hoverName?.string?.let(::appendLine)
                }
            }
        }

    @Extension
    fun isTabLurking(tab: AdvancementTab): Boolean {
        val mode = activeSearchMode ?: return false
        if (tab.rootAdvancement.isFogRootHint) {
            return false
        }
        if (mode.usesVirtualTab) {
            return true
        }
        if (mode == AdvancementsSearchMode.TREE) {
            return searchQuery.isNotEmpty() && screen.countTreeSearchResultsIn(tab.id) == 0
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
            /* narration = */ VanillaLang.search,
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
            target = "Lnet/minecraft/client/gui/screens/advancements/AdvancementsScreen;extractTooltips(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V"
        )]
    )
    fun extractSearch(screen: AdvancementsScreen, graphics: GuiGraphicsExtractor, op: Op<Unit>) {
        graphics.blit(
            GuiPipeline.TEXTURED,
            SearchTexture.ID,
            boxX, boxY,
            SearchTexture.Box.U.toFloat(), SearchTexture.Box.V.toFloat(),
            SearchTexture.Box.WIDTH, SearchTexture.Box.HEIGHT,
            SearchTexture.WIDTH, SearchTexture.HEIGHT,
        )
        editText?.apply {
            x = boxX + EDIT_TEXT_PADDING
            y = boxY + EDIT_TEXT_PADDING
            extractRenderState(graphics)
        }
        extractButtons(graphics)
        op(screen, graphics)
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
            !mode.requiresQuery && searchQuery.isEmpty() -> mode.displayName
            else -> VanillaLang.search
        }
        val right = buttonsX - BUTTONS_LEFT_MARGIN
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
            screen.focused = editText
            if (activeSearchMode == null && editText.value.isNotEmpty()) {
                activeSearchMode = preferredSearchMode
            }
            return true
        }
        if (event.isLeftMouse) {
            val mouseX = event.x.toInt()
            val mouseY = event.y.toInt()
            val modeButtonsX = forEachModeButton { mode, buttonX, buttonY ->
                if (isHoveringButton(mouseX, mouseY, buttonX, buttonY)) {
                    preferredSearchMode = mode
                    val canActivate = !mode.requiresQuery || searchQuery.isNotEmpty()
                    activeSearchMode = if (activeSearchMode == mode || !canActivate) null else mode
                    return true
                }
            }
            forEachActionButton(modeButtonsX) { action, buttonX, buttonY ->
                if (isHoveringButton(mouseX, mouseY, buttonX, buttonY)) {
                    onActionClick(action)
                    return true
                }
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
    fun insertBehindWindowStratum(graphics: GuiGraphicsExtractor, op: Op<Unit>) {
        graphics.nextStratum()
        op(graphics)
    }

    @Extension
    fun extractBehindWindow(graphics: GuiGraphicsExtractor, block: () -> Unit) {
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

    @WrapMethod(method = ["onAdvancementsUpdated"])
    fun researchOnAdvancementsUpdate(op: Op<Unit>) {
        op()
        refreshSearch()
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
            ModLang.advancementsNotFound(searchQuery),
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

    private fun extractButtons(graphics: GuiGraphicsExtractor) {
        val selectedMode = activeSearchMode ?: preferredSearchMode
        val modeButtonsX = forEachModeButton { mode, buttonX, buttonY ->
            val isActive = mode == activeSearchMode
            val isSelected = mode == selectedMode
            val pixel = if (isActive) ReusablePixel.GOLD else ReusablePixel.SHADOW
            val offsetY = if (isSelected) -1 else 0
            drawPixelIcon(graphics, mode.icon, buttonX, buttonY, pixel, offsetY)
            if (isSelected) {
                repeat(BUTTON_ICON_SIZE) { dx -> pixel.draw(graphics, buttonX + dx, buttonY + BUTTON_ICON_SIZE) }
            }
            if (isHoveringButton(graphics.mouseX(), graphics.mouseY(), buttonX, buttonY)) {
                graphics.requestCursor(CursorTypes.POINTING_HAND)
                graphics.setTooltipForNextFrame(screen.font, mode.displayName, graphics.mouseX(), graphics.mouseY())
            }
        }
        val separatorX = modeButtonsX - ACTIONS_SEPARATOR_SPACING - ACTIONS_SEPARATOR_WIDTH
        val separatorY = buttonY + (BUTTON_ICON_SIZE - ACTIONS_SEPARATOR_HEIGHT) / 2
        repeat(ACTIONS_SEPARATOR_HEIGHT) { dy -> ReusablePixel.HIGHLIGHT.draw(graphics, separatorX, separatorY + dy) }
        forEachActionButton(modeButtonsX) { action, buttonX, buttonY ->
            val isHovered = isHoveringButton(graphics.mouseX(), graphics.mouseY(), buttonX, buttonY)
            val pixel = if (isHovered) ReusablePixel.GOLD else ReusablePixel.SHADOW
            drawPixelIcon(graphics, action.icon, buttonX, buttonY, pixel)
            if (isHovered) {
                graphics.requestCursor(CursorTypes.POINTING_HAND)
                graphics.setTooltipForNextFrame(screen.font, action.displayName, graphics.mouseX(), graphics.mouseY())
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
        modeButtonsX: Int,
        block: (action: AdvancementsActionButton, x: Int, y: Int) -> Unit,
    ): Int {
        val separatorX = modeButtonsX - ACTIONS_SEPARATOR_SPACING - ACTIONS_SEPARATOR_WIDTH
        var buttonX = separatorX - ACTIONS_SEPARATOR_SPACING
        AdvancementsActionButton.RTL_ORDER.forEachIndexed { index, action ->
            if (index > 0) buttonX -= BUTTONS_SPACING
            buttonX -= BUTTON_ICON_SIZE
            block(action, buttonX, buttonY)
        }
        return buttonX
    }

    private fun isHoveringButton(mouseX: Int, mouseY: Int, buttonX: Int, buttonY: Int): Boolean {
        val clearance = 1
        return mouseX in buttonX - clearance..<(buttonX + BUTTON_ICON_SIZE + clearance) &&
                mouseY in buttonY - clearance..<(buttonY + BUTTON_ICON_SIZE + clearance)
    }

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
        private const val ACTIONS_SEPARATOR_HEIGHT = 4

        private val CONFUSED_EVEN_LABEL = Component.literal(":/")
        private val CONFUSED_ODD_LABEL = Component.literal(":\\")

        private var preferredSearchMode = AdvancementsSearchMode.DEFAULT
    }
}

@KMixin<AdvancementsScreen>(Side.Client)
abstract class AdvancementsSearchGridModeScreen(@Origin private val screen: AdvancementsScreen) {

    private val virtualTabRoot by lazy {
        val holder = buildAdvancementHolder(AdvancementsSearchGridModeTab.TAB_ID) {
            rootDisplay(hidden = true)
        }
        AdvancementNode(holder, null)
    }

    private val virtualTab = requireNotNull(AdvancementTab.create(screen.minecraft, screen, 0, virtualTabRoot))
    private val searchResults = mutableListOf<AdvancementSearchCandidate>()

    private var gridColumns = 0
    private var gridHorizontalMargin = 0
    private var lastQuery = ""

    @Extension
    fun resolveGridSearchResultClickListener(tab: AdvancementTab): AdvancementClickListener? {
        if (!tab.isGridSearchResults) {
            return null
        }
        return AdvancementClickListener { clickedId ->
            if (screen.startFlashing(clickedId, AdvancementFlashingMode.FRAME)) {
                screen.activeSearchMode = null
                return@AdvancementClickListener true
            }
            return@AdvancementClickListener false
        }
    }

    @Extension
    fun searchInGridMode(query: String) {
        val isQueryChanged = query != lastQuery
        lastQuery = query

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
                    if (node.advancement().isRoot) Int.MIN_VALUE
                    else TYPE_ORDER.indexOf(display.type).takeIf { it != -1 } ?: Int.MAX_VALUE
                }
                .thenBy { (id) -> id }
        )
        updateGrid(resetScrollY = isQueryChanged)
    }

    @WrapMethod(method = ["extractRenderState"])
    fun updateGridBounds(graphics: GuiGraphicsExtractor, op: Op<Unit>) {
        if (screen.activeSearchMode == AdvancementsSearchMode.GRID) {
            val treeWidth = screen.treeWidth
            val maxFrameSize = Widget.FRAME_SIZE + 2
            val columnsCount = treeWidth / maxFrameSize
            val rowWidth = maxFrameSize * columnsCount
            val offsetX = (treeWidth - rowWidth - Widget.TitleBox.CAP_WIDTH) / 2
            if (gridColumns != columnsCount || gridHorizontalMargin != offsetX) {
                gridColumns = columnsCount
                gridHorizontalMargin = offsetX
                updateGrid()
            }
            virtualTab.clampScroll()
            virtualTab.setScroll(gridHorizontalMargin.toDouble(), virtualTab.scrollY)
        }
        op(graphics)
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

    private fun updateGrid(resetScrollY: Boolean = false) {
        val prevScrollY = virtualTab.scrollY
        val prevHoveredId = virtualTab.hovered?.advancementId
        val prevFade = virtualTab.fade
        virtualTab.resetContents()
        if (searchResults.isEmpty()) return
        val targetScrollY = if (resetScrollY) Tree.PADDING.toDouble() else prevScrollY
        virtualTab.setScroll(gridHorizontalMargin.toDouble(), targetScrollY)
        virtualTab.markCentered()
        var parentNode = virtualTabRoot
        var x = 0
        var y = 0
        searchResults.forEach { (id, node, display, progress) ->
            val originalAdvancement = node.advancement()
            val childHolder = buildAdvancementHolder(id) {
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
        virtualTab.clampScroll()
        virtualTab.setScroll(gridHorizontalMargin.toDouble(), virtualTab.scrollY)
        if (prevHoveredId != null) {
            val restoredWidget = virtualTab.getWidget(prevHoveredId)
            if (restoredWidget != null) {
                virtualTab.hovered = restoredWidget
                virtualTab.fade = prevFade
            }
        }
    }

    @KShadow(PRIVATE, FINAL)
    abstract val advancements: ClientAdvancements

    companion object {
        private val TYPE_ORDER = listOf(AdvancementType.TASK, AdvancementType.GOAL, AdvancementType.CHALLENGE)
    }
}

@KMixin<AdvancementTab>(Side.Client)
abstract class AdvancementsSearchGridModeTab(@Origin val tab: AdvancementTab) {

    @Extension
    val isGridSearchResults: Boolean get() = tab.id == TAB_ID

    @WrapWithCondition(
        method = ["extractContents"],
        at = [At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blit(Lnet/minecraft/client/gui/GuiPipeline;Lnet/minecraft/resources/Identifier;IIFFIIII)V"
        )]
    )
    fun hideBackground(
        graphics: GuiGraphicsExtractor,
        pipeline: GuiPipeline,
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
        val TAB_ID = Identifier.fromNamespaceAndPath("advancements_explorer-search", "grid/root")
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
        val foundCountStr = screen.countTreeSearchResultsIn(id).takeIf { it > 0 } ?: "-"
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
            return tab.screen.leadsToTreeSearchResult(tab.id, widget.advancementId)
        }

    private val isSearchResult: Boolean
        get() = widget.screen?.activeSearchMode == AdvancementsSearchMode.TREE && !widget.isFogTaskHint

    private val isHidden: Boolean
        get() {
            if (!isSearchResult) return false
            val tab = widget.tab ?: return false
            return !tab.screen.isTreeSearchResult(tab.id, widget.advancementId)
        }

    @WrapWithCondition(
        method = ["extractRenderState"],
        at = [At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blitSprite(Lnet/minecraft/client/gui/GuiPipeline;Lnet/minecraft/resources/Identifier;IIII)V"
        )]
    )
    fun hideFrame(
        graphics: GuiGraphicsExtractor,
        pipeline: GuiPipeline,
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
    fun fadeItem(graphics: GuiGraphicsExtractor, stack: ItemStack, itemX: Int, itemY: Int, op: Op<Unit>) {
        if (!isHidden) {
            return op(graphics, stack, itemX, itemY)
        }
        graphics.withItemTempAlpha(MISMATCH_ALPHA) {
            op(graphics, stack, itemX, itemY)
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

    companion object {
        private const val MISMATCH_ALPHA = 0.5f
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
    fun detectLurkHover(windowLeft: Int, windowTop: Int, mouseX: Double, mouseY: Double, op: Op<Boolean>): Boolean {
        if (isTabHovered || isTabSelected || !isLurking) {
            return op(windowLeft, windowTop, mouseX, mouseY)
        }
        val (dx, dy) = lurkOffset
        return op(windowLeft + dx, windowTop + dy, mouseX, mouseY)
    }

    @WrapMethod(method = ["extractTab"])
    fun lurkExtractTab(graphics: GuiGraphicsExtractor, xo: Int, yo: Int, selected: Boolean, op: Op<Unit>) {
        isTabHovered = tab.isMouseOver(
            tab.screen.windowLeft, tab.screen.windowTop,
            graphics.mouseX().toDouble(), graphics.mouseY().toDouble(),
        )
        isTabSelected = selected
        if (isTabHovered || selected || !isLurking) {
            return op(graphics, xo, yo, selected)
        }
        tab.screen.extractBehindWindow(graphics) {
            graphics.withSpriteTempAlpha(LURK_ALPHA) {
                graphics.withSpriteTempTint(LURK_TINT) {
                    val (dx, dy) = lurkOffset
                    op(graphics, xo + dx, yo + dy, selected)
                }
            }
        }
    }

    @WrapMethod(method = ["extractIcon"])
    fun lurkTabIcon(graphics: GuiGraphicsExtractor, windowLeft: Int, windowTop: Int, op: Op<Unit>) {
        if (!isLurking) {
            return op(graphics, windowLeft, windowTop)
        }
        fun extract(withOffset: Boolean = false) {
            graphics.withItemTempAlpha(LURK_ALPHA) {
                graphics.withItemTempTint(LURK_TINT) {
                    if (withOffset) {
                        val (dx, dy) = lurkOffset
                        op(graphics, windowLeft + dx, windowTop + dy)
                    } else {
                        op(graphics, windowLeft, windowTop)
                    }
                }
            }
        }
        if (isTabHovered || isTabSelected) {
            extract()
        } else {
            tab.screen.extractBehindWindow(graphics) { extract(withOffset = true) }
        }
    }

    companion object {
        private const val LURK_SHIFT = 8
        private const val LURK_ALPHA = 0.5f

        private val LURK_TINT = ARGB.colorFromFloat(1f, 0.8f, 0.8f, 0.8f)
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
        return AdvancementClickListener { clickedId ->
            screen.clearSearchQuery()
            screen.activeSearchMode = AdvancementsSearchMode.CRITERIA
            selectedCandidateIndex = candidates.indexOfFirstOrNull { (id) -> id == clickedId } ?: 0
            return@AdvancementClickListener true
        }
    }

    @Extension
    fun searchInCriteriaMode() {
        updateCandidates()
        updateResults()
    }

    @WrapMethod(method = ["extractInside"])
    fun extractCriteriaGui(graphics: GuiGraphicsExtractor, op: Op<Unit>) {
        if (screen.activeSearchMode != AdvancementsSearchMode.CRITERIA) {
            return op(graphics)
        }
        val (entries, selectedIndex) = if (screen.searchQuery.isNotEmpty()) {
            searchResults to selectedSearchResultIndex
        } else {
            candidates to selectedCandidateIndex
        }
        if (entries.isEmpty()) return op(graphics)
        val selected = entries.getOrNull(selectedIndex ?: return) ?: return
        graphics.enableScissor(screen.treeLeft, screen.treeTop, screen.treeRight, screen.treeBottom)
        graphics.pose().pushMatrix()
        graphics.pose().translate(screen.treeLeft.toFloat(), screen.treeTop.toFloat())
        val centerWidget = getWidgetFor(selected)
        centerWidget.extractHover(graphics, 0, 0, 0.0f, screen.treeLeft, screen.treeTop, screen.width)

        graphics.pose().popMatrix()
        graphics.disableScissor()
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

    private fun updateCandidates() {
        widgetsCache.clear()
        val idToRestore = selectedCandidateIndex?.let { candidates.getOrNull(it) }?.id
        candidates = advancements.searchCandidates().filter { it.node.isProgressible }.toList()
        selectedCandidateIndex = when {
            candidates.isEmpty() -> null
            idToRestore != null -> candidates.indexOfFirstOrNull { (id) -> id == idToRestore } ?: 0
            else -> 0
        }
    }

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
            resetLocation()
            forceShowTooltipBelowRight = true
        }
    }

    @KShadow(PRIVATE, FINAL)
    abstract val advancements: ClientAdvancements

    @KShadow(PRIVATE)
    abstract val selectedTab: AdvancementTab?
}

@KMixin<AdvancementWidget>(Side.Client)
abstract class AdvancementWidgetTooltipHighlighter {
    @WrapMethod(method = ["extractMultilineText"])
    fun AdvancementWidget.highlightFoundSearchQuery(
        graphics: GuiGraphicsExtractor,
        lines: List<FormattedCharSequence>,
        x: Int, y: Int,
        color: Int,
        op: Op<Unit>
    ) {
        val screen = screen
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
        val advancementId = node.holder().id
        val progress = getProgressFor(advancementId) ?: return@mapNotNull null
        if (display.hidden && !progress.isDone) return@mapNotNull null
        AdvancementSearchCandidate(advancementId, node, display, progress)
    }

private data class AdvancementSearchCandidate(
    val id: Identifier,
    val node: AdvancementNode,
    val display: DisplayInfo,
    val progress: AdvancementProgress,
)

private const val DARK_GOLD_COLOR = 0xFFB98F2C.toInt()
private const val GOLDEN_PATH_COLOR = 0xFFDBA213.toInt()
