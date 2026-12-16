package io.github.diskria.achievetodo.features.advancements.fixes

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod
import com.llamalad7.mixinextras.injector.wrapoperation.Operation
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation
import com.llamalad7.mixinextras.sugar.Local
import com.mojang.blaze3d.platform.cursor.CursorType
import com.mojang.blaze3d.platform.cursor.CursorTypes
import io.github.diskria.achievetodo.extensions.Op
import io.github.diskria.achievetodo.extensions.advancementId
import io.github.diskria.achievetodo.extensions.id
import io.github.diskria.achievetodo.extensions.invoke
import io.github.diskria.achievetodo.features.advancements.AdvancementsScreenTexture
import io.github.diskria.achievetodo.features.advancements.frameSpritePadH
import io.github.diskria.achievetodo.features.advancements.frameSpritePadV
import io.github.diskria.achievetodo.features.advancements.resize.treeHeight
import io.github.diskria.achievetodo.features.advancements.resize.treeWidth
import io.github.diskria.achievetodo.features.advancements.resize.windowLeft
import io.github.diskria.achievetodo.features.advancements.resize.windowTop
import io.github.diskria.lapis.annotations.*
import net.minecraft.advancements.AdvancementHolder
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.advancements.AdvancementTab
import net.minecraft.client.gui.screens.advancements.AdvancementWidget
import net.minecraft.resources.Identifier
import org.spongepowered.asm.mixin.injection.At
import org.spongepowered.asm.mixin.injection.Inject
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo
import javax.lang.model.element.Modifier.*

@KMixin<AdvancementTab>(Side.Client)
abstract class AdvancementTabFixes(@Origin val tab: AdvancementTab) {

    private var initialMinX = 0
    private var initialMaxX = 0
    private var initialMinY = 0
    private var initialMaxY = 0
    private var lastTreeWidth = -1
    private var lastTreeHeight = -1
    private var wasHoveredId: Identifier? = null

    @Extension
    fun resetContents() {
        widgets.clear()
        widgets[root.advancement] = root.apply { clearChildren() }
        resetHovered()
        minX = Int.MAX_VALUE
        minY = Int.MAX_VALUE
        maxX = Int.MIN_VALUE
        maxY = Int.MIN_VALUE
        setScroll(0.toDouble(), 0.toDouble())
        resetCentered()
    }

    @Extension
    fun resetHovered() {
        hovered = null
        fade = 0f
    }

    @Extension
    fun markCentered() {
        centered = true
    }

    @Extension
    fun resetCentered() {
        centered = false
    }

    @Extension
    fun scrollTo(x: Double, y: Double) {
        val dx = -(scrollX + x)
        val dy = -(scrollY + y)
        scrollBy(dx, dy)
    }

    @Extension
    fun setScroll(x: Double, y: Double) {
        scrollX = x
        scrollY = y
    }

    @Extension
    fun getWidgetFor(advancementId: Identifier): AdvancementWidget? =
        widgets.entries.firstOrNull { (advancement, _) -> advancement.id == advancementId }?.value

    @Extension
    fun saveScroll() {
        if (!centered) return
        val x = scrollX.takeIf { tab.canScrollHorizontally() }
        val y = scrollY.takeIf { tab.canScrollVertically() }
        if (x != null || y != null) {
            AdvancementsScreenFixes.savedScrolls[tab.id] = x to y
        } else {
            AdvancementsScreenFixes.savedScrolls.remove(tab.id)
        }
    }

    @Extension
    fun clampScroll() {
        if (!centered || minX > maxX || minY > maxY) return
        val treeWidth = tab.screen.treeWidth
        val treeHeight = tab.screen.treeHeight
        if (lastTreeWidth != -1 && lastTreeWidth != treeWidth) {
            scrollX += (treeWidth - lastTreeWidth) / 2.0
        }
        if (lastTreeHeight != -1 && lastTreeHeight != treeHeight) {
            scrollY += (treeHeight - lastTreeHeight) / 2.0
        }
        lastTreeWidth = treeWidth
        lastTreeHeight = treeHeight
        val minLimitX = minOf(treeWidth - maxX, -minX).toDouble()
        val maxLimitX = maxOf(treeWidth - maxX, -minX).toDouble()
        val minLimitY = minOf(treeHeight - maxY, -minY).toDouble()
        val maxLimitY = maxOf(treeHeight - maxY, -minY).toDouble()
        scrollX = scrollX.coerceIn(minLimitX, maxLimitX)
        scrollY = scrollY.coerceIn(minLimitY, maxLimitY)
    }

    @Inject(method = ["<init>"], at = [At("RETURN")])
    fun captureInitialBounds(ci: CallbackInfo) {
        initialMinX = minX
        initialMaxX = maxX
        initialMinY = minY
        initialMaxY = maxY
    }

    @WrapMethod(method = ["copyPosition"])
    fun saveTabState(source: AdvancementTab, op: Operation<Unit>) {
        op(source)
        minX = initialMinX
        maxX = initialMaxX
        minY = initialMinY
        maxY = initialMaxY
        fade = source.fade
        wasHoveredId = source.hovered?.advancementId
    }

    @WrapMethod(method = ["centerIfNeeded"])
    fun restoreTabState(op: Op<Unit>) {
        val wasCentered = centered
        op()
        if (!wasCentered && centered) {
            AdvancementsScreenFixes.savedScrolls[tab.id]?.let { (savedX, savedY) ->
                if (savedX != null && tab.canScrollHorizontally()) scrollX = savedX
                if (savedY != null && tab.canScrollVertically()) scrollY = savedY
            }
        }
        wasHoveredId?.let { id ->
            wasHoveredId = null
            hovered = tab.getWidgetFor(id)
            if (hovered == null) {
                tab.resetHovered()
            }
        }
        clampScroll()
    }

    @WrapOperation(
        method = ["scroll"], at = [At(value = "INVOKE", target = "Ljava/lang/Math;clamp(DDD)D", ordinal = 0)]
    )
    fun fixScrollXClamp(value: Double, min: Double, max: Double, op: Op<Double>) = op(value, min, -minX.toDouble())

    @WrapOperation(
        method = ["scroll"], at = [At(value = "INVOKE", target = "Ljava/lang/Math;clamp(DDD)D", ordinal = 1)]
    )
    fun fixScrollYClamp(value: Double, min: Double, max: Double, op: Op<Double>) = op(value, min, -minY.toDouble())

    @WrapOperation(
        method = ["addWidget"],
        at = [At(value = "INVOKE", target = "Ljava/lang/Math;min(II)I", ordinal = 0)]
    )
    context(
        @Local(argsOnly = true, name = ["widget"]) widget: AdvancementWidget,
    )
    fun fixVisualMinX(minX: Int, x0: Int, op: Op<Int>) =
        op(
            minX,
            widget.x + AdvancementsScreenTexture.Widget.TitleBox.CAP_WIDTH + widget.frameSpritePadH - AdvancementsScreenTexture.Tree.PADDING
        )

    @WrapOperation(
        method = ["addWidget"],
        at = [At(value = "INVOKE", target = "Ljava/lang/Math;max(II)I", ordinal = 0)]
    )
    context(
        @Local(argsOnly = true, name = ["widget"]) widget: AdvancementWidget,
    )
    fun fixVisualMaxX(maxX: Int, x1: Int, op: Op<Int>) =
        op(
            maxX,
            widget.x + AdvancementsScreenTexture.Widget.TitleBox.CAP_WIDTH + AdvancementsScreenTexture.Widget.FRAME_SIZE - widget.frameSpritePadH + AdvancementsScreenTexture.Tree.PADDING
        )

    @WrapOperation(
        method = ["addWidget"],
        at = [At(value = "INVOKE", target = "Ljava/lang/Math;min(II)I", ordinal = 1)]
    )
    context(
        @Local(argsOnly = true, name = ["widget"]) widget: AdvancementWidget,
    )
    fun fixVisualMinY(minY: Int, y0: Int, op: Op<Int>) =
        op(minY, widget.y + widget.frameSpritePadV - AdvancementsScreenTexture.Tree.PADDING)

    @WrapOperation(
        method = ["addWidget"],
        at = [At(value = "INVOKE", target = "Ljava/lang/Math;max(II)I", ordinal = 1)]
    )
    context(
        @Local(argsOnly = true, name = ["widget"]) widget: AdvancementWidget,
    )
    fun fixVisualMaxY(maxY: Int, y1: Int, op: Op<Int>) =
        op(
            maxY,
            widget.y + AdvancementsScreenTexture.Widget.FRAME_SIZE - widget.frameSpritePadV + AdvancementsScreenTexture.Tree.PADDING
        )

    @WrapWithCondition(
        method = ["extractTab"],
        at = [At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;requestCursor(Lcom/mojang/blaze3d/platform/cursor/CursorType;)V"
        )]
    )
    fun disableOverTabCheckDuplicate(graphics: GuiGraphicsExtractor, cursor: CursorType) = false

    @WrapMethod(method = ["extractTab"])
    fun reuseExistingOverTabCheck(
        graphics: GuiGraphicsExtractor,
        xo: Int, yo: Int,
        selected: Boolean,
        op: Op<Unit>
    ) {
        op(graphics, xo, yo, selected)
        if (selected) return
        val isOverTab = tab.isMouseOver(
            tab.screen.windowLeft, tab.screen.windowTop,
            graphics.mouseX().toDouble(), graphics.mouseY().toDouble(),
        )
        if (isOverTab) {
            graphics.requestCursor(CursorTypes.POINTING_HAND)
        }
    }

    @WrapMethod(method = ["addWidget"])
    fun onAddWidget(widget: AdvancementWidget, op: Op<Unit>) {
        widget.tab = tab
        op(widget)
    }

    @KShadow(PRIVATE, FINAL)
    abstract val root: AdvancementWidget

    @KShadow(PRIVATE, FINAL)
    abstract val widgets: MutableMap<AdvancementHolder, AdvancementWidget>

    @KShadow(PRIVATE)
    abstract var scrollX: Double

    @MappingName("scrollY")
    @KShadow(PRIVATE)
    abstract var scrollYInternal: Double

    @Extension
    var scrollY: Double
        get() = scrollYInternal
        set(value) {
            scrollYInternal = value
        }

    @KShadow(PRIVATE)
    abstract var minX: Int

    @KShadow(PRIVATE)
    abstract var minY: Int

    @KShadow(PRIVATE)
    abstract var maxX: Int

    @KShadow(PRIVATE)
    abstract var maxY: Int

    @MappingName("fade")
    @KShadow(PRIVATE)
    abstract var fadeInternal: Float

    @Extension
    var fade: Float
        get() = fadeInternal
        set(value) {
            fadeInternal = value
        }

    @KShadow(PRIVATE)
    abstract var centered: Boolean

    @MappingName("hovered")
    @KShadow(PRIVATE)
    abstract var hoveredInternal: AdvancementWidget?

    @Extension
    var hovered: AdvancementWidget?
        get() = hoveredInternal
        set(value) {
            hoveredInternal = value
        }

    @MappingName("scroll")
    @KShadow(PUBLIC)
    abstract fun scrollBy(dx: Double, dy: Double)
}
