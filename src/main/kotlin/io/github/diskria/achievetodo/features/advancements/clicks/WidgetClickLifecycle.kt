package io.github.diskria.achievetodo.features.advancements.clicks

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod
import com.mojang.blaze3d.platform.InputConstants
import com.mojang.blaze3d.platform.cursor.CursorTypes
import io.github.diskria.achievetodo.extensions.Op
import io.github.diskria.achievetodo.extensions.advancementId
import io.github.diskria.achievetodo.extensions.getNode
import io.github.diskria.achievetodo.extensions.invoke
import io.github.diskria.achievetodo.features.advancements.fixes.getWidgetFor
import io.github.diskria.achievetodo.features.advancements.fixes.resetHovered
import io.github.diskria.achievetodo.features.advancements.search.isGridSearchResults
import io.github.diskria.achievetodo.features.advancements.search.resolveGridSearchResultClickListener
import io.github.diskria.achievetodo.features.advancements.search.resolveOpenCriteriaClickListener
import io.github.diskria.lapis.annotations.*
import net.minecraft.advancements.AdvancementHolder
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.advancements.AdvancementTab
import net.minecraft.client.gui.screens.advancements.AdvancementWidget
import net.minecraft.client.gui.screens.advancements.AdvancementsScreen
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.client.multiplayer.ClientAdvancements
import net.minecraft.resources.Identifier
import net.minecraft.util.Util
import javax.lang.model.element.Modifier.FINAL
import javax.lang.model.element.Modifier.PRIVATE

fun interface AdvancementClickListener {
    operator fun invoke(id: Identifier): Boolean
}

@KMixin<AdvancementsScreen>(Side.Client)
abstract class WidgetClickLifecycle(@Origin val screen: AdvancementsScreen) {

    private var hoveredInTab: AdvancementTab? = null
    private var hoveredWidget: AdvancementWidget? = null
    private var clickedWidget: AdvancementWidget? = null
    private var onClickListener: AdvancementClickListener? = null
    private var clickStartX = 0.0
    private var clickStartY = 0.0
    private var clickStartTimeMillis = 0L

    @Extension
    fun onWidgetHovered(tab: AdvancementTab, widget: AdvancementWidget) {
        if (hoveredInTab === tab && hoveredWidget === widget) return
        val listener = with(screen) {
            val node = advancements.getNode(widget.advancementId) ?: return@with null
            resolveGridSearchResultClickListener(tab)
                ?: resolveOpenCriteriaClickListener(node)
                ?: resolveOpenLinkClickListener(node)
        }
        if (listener != null) {
            hoveredInTab = tab
            hoveredWidget = widget
            onClickListener = listener
        } else {
            resetWidgetClick()
        }
    }

    @Extension
    fun resetWidgetClick() {
        hoveredInTab = null
        hoveredWidget = null
        clickedWidget = null
        onClickListener = null
    }

    @WrapMethod(method = ["extractRenderState"])
    fun markHoveredAsClickable(graphics: GuiGraphicsExtractor, op: Op<Unit>) {
        op(graphics)
        if (hoveredWidget != null && !isScrolling) {
            graphics.requestCursor(CursorTypes.POINTING_HAND)
        }
    }

    @WrapMethod(method = ["mouseClicked"])
    fun switchHoveredToClicked(event: MouseButtonEvent, doubleClick: Boolean, op: Op<Boolean>): Boolean {
        if (hoveredWidget != null && event.isClickButton) {
            clickedWidget = hoveredWidget
            clickStartX = event.x
            clickStartY = event.y
            clickStartTimeMillis = Util.getMillis()
        }
        return op(event, doubleClick)
    }

    @WrapMethod(method = ["mouseScrolled"])
    fun cancelClickOnScroll(mouseX: Double, mouseY: Double, dx: Double, dy: Double, op: Op<Boolean>): Boolean {
        clickedWidget = null
        return op(mouseX, mouseY, dx, dy)
    }

    @WrapMethod(method = ["mouseDragged"])
    fun cancelClickOnDrag(event: MouseButtonEvent, dx: Double, dy: Double, op: Op<Boolean>): Boolean {
        if (clickedWidget != null) {
            val distX = event.x - clickStartX
            val distY = event.y - clickStartY
            if (distX * distX + distY * distY > DRAG_THRESHOLD_SQ) {
                clickedWidget = null
            }
        }
        return op(event, dx, dy)
    }

    @WrapMethod(method = ["mouseReleased"])
    fun finalizeClick(event: MouseButtonEvent, op: Op<Boolean>): Boolean {
        if (event.isClickButton) {
            val tab = hoveredInTab
            val hovered = hoveredWidget
            val clicked = clickedWidget
            val onClick = onClickListener
            clickedWidget = null
            if (tab != null && hovered != null && clicked != null && onClick != null && clicked === hovered) {
                if (Util.getMillis() - clickStartTimeMillis <= MAX_CLICK_DURATION_MS) {
                    if (onClick(clicked.advancementId)) {
                        resetWidgetClick()
                        tab.resetHovered()
                    }
                }
            }
        }
        return op(event)
    }

    @WrapMethod(method = ["onAdvancementsUpdated"])
    fun restoreClickOnAdvancementsUpdate(op: Op<Unit>) {
        val oldTab = hoveredInTab
        val oldHoveredId = hoveredWidget?.advancementId
        val oldClickedId = clickedWidget?.advancementId
        resetWidgetClick()
        op()
        if (oldTab == null || oldHoveredId == null) return
        val newTab = if (oldTab.isGridSearchResults) {
            oldTab
        } else {
            val node = advancements.getNode(oldHoveredId) ?: return
            tabs[node.root().holder()] ?: return
        }
        val newWidget = newTab.getWidgetFor(oldHoveredId) ?: return
        onWidgetHovered(newTab, newWidget)
        if (oldClickedId == oldHoveredId) {
            clickedWidget = newWidget
        }
    }

    @WrapMethod(method = ["removed"])
    fun resetOnClose(op: Op<Unit>) {
        resetWidgetClick()
        op()
    }

    @KShadow(PRIVATE, FINAL)
    abstract val tabs: Map<AdvancementHolder, AdvancementTab>

    @KShadow(PRIVATE, FINAL)
    abstract val advancements: ClientAdvancements

    @KShadow(PRIVATE)
    abstract val selectedTab: AdvancementTab?

    @KShadow(PRIVATE)
    abstract val isScrolling: Boolean
}

@KMixin<AdvancementTab>(Side.Client)
abstract class WidgetHoverTracker {

    @WrapMethod(method = ["tick"])
    fun AdvancementTab.updateHovered(relativeMouseX: Int, relativeMouseY: Int, op: Op<Unit>) {
        op(relativeMouseX, relativeMouseY)
        hovered?.let { screen.onWidgetHovered(this, it) } ?: screen.resetWidgetClick()
    }

    @KShadow(PRIVATE)
    abstract val hovered: AdvancementWidget?
}

private val MouseButtonEvent.isClickButton get() = button() == InputConstants.MOUSE_BUTTON_LEFT
private const val DRAG_THRESHOLD_SQ = 4.0 * 4.0
private const val MAX_CLICK_DURATION_MS = 500L
