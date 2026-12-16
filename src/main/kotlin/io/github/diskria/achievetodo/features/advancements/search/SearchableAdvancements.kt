package io.github.diskria.achievetodo.features.advancements.search

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod
import com.llamalad7.mixinextras.injector.wrapoperation.Operation
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation
import com.mojang.blaze3d.platform.InputConstants
import com.mojang.blaze3d.platform.cursor.CursorTypes
import io.github.diskria.achievetodo.ModLang
import io.github.diskria.achievetodo.VanillaLang
import io.github.diskria.achievetodo.extensions.*
import io.github.diskria.achievetodo.features.advancements.AdvancementsScreenTexture.ReusablePixel
import io.github.diskria.achievetodo.features.advancements.AdvancementsScreenTexture.Tree
import io.github.diskria.achievetodo.features.advancements.AdvancementsScreenTexture.Window
import io.github.diskria.achievetodo.features.advancements.draw
import io.github.diskria.achievetodo.features.advancements.flashing.FlashingType
import io.github.diskria.achievetodo.features.advancements.flashing.startFlashing
import io.github.diskria.achievetodo.features.advancements.flashing.stopFlashing
import io.github.diskria.achievetodo.features.advancements.fog.isFogRootHint
import io.github.diskria.achievetodo.features.advancements.overrides.RequirementDisplayInfo
import io.github.diskria.achievetodo.features.advancements.resize.treeLeft
import io.github.diskria.achievetodo.features.advancements.resize.treeRight
import io.github.diskria.achievetodo.features.advancements.resize.windowLeft
import io.github.diskria.achievetodo.features.advancements.resize.windowTop
import io.github.diskria.achievetodo.overrides.addWidget
import io.github.diskria.achievetodo.overrides.setInitialFocus
import io.github.diskria.achievetodo.utils.*
import io.github.diskria.lapis.annotations.*
import net.minecraft.advancements.AdvancementHolder
import net.minecraft.advancements.DisplayInfo
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.GuiPipeline
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.screens.advancements.AdvancementTab
import net.minecraft.client.gui.screens.advancements.AdvancementTabType.*
import net.minecraft.client.gui.screens.advancements.AdvancementsScreen
import net.minecraft.client.input.CharacterEvent
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.client.input.PreeditEvent
import net.minecraft.client.multiplayer.ClientAdvancements
import net.minecraft.locale.Language
import net.minecraft.network.chat.Component
import net.minecraft.util.ARGB
import net.minecraft.util.CommonColors
import net.minecraft.world.item.CreativeModeTab
import org.spongepowered.asm.mixin.injection.At
import javax.lang.model.element.Modifier.FINAL
import javax.lang.model.element.Modifier.PRIVATE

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
        advancements: ClientAdvancements,
        selectedTab: AdvancementHolder,
        tellServer: Boolean,
        op: Op<Unit>
    ) {
        if (activeSearchMode?.usesVirtualTab == true) {
            activeSearchMode = null
        }
        op(advancements, selectedTab, tellServer)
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
                screen.startFlashing(target.id, FlashingType.FRAME)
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
