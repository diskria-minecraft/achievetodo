package io.github.diskria.achievetodo.qol

import com.llamalad7.mixinextras.injector.ModifyExpressionValue
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation
import com.llamalad7.mixinextras.sugar.Local
import com.mojang.blaze3d.platform.cursor.CursorType
import com.mojang.renderpearl.api.pipeline.RenderPipeline
import io.github.diskria.achievetodo.extensions.Op
import io.github.diskria.achievetodo.extensions.invoke
import io.github.diskria.achievetodo.extensions.toEven
import io.github.diskria.achievetodo.qol.AdvancementsScreenTexture.ReusablePixel
import io.github.diskria.achievetodo.qol.AdvancementsScreenTexture.Tab
import io.github.diskria.achievetodo.qol.AdvancementsScreenTexture.Tree
import io.github.diskria.achievetodo.qol.AdvancementsScreenTexture.Window
import io.github.diskria.achievetodo.utils.clampScroll
import io.github.diskria.lapis.annotations.*
import net.minecraft.advancements.AdvancementHolder
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.layouts.HeaderAndFooterLayout
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.gui.screens.advancements.AdvancementTab
import net.minecraft.client.gui.screens.advancements.AdvancementTabType
import net.minecraft.client.gui.screens.advancements.AdvancementsScreen
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.resources.Identifier
import net.minecraft.util.CommonColors
import net.minecraft.util.Mth
import org.lwjgl.sdl.SDLMouse
import org.spongepowered.asm.mixin.injection.At
import java.util.*
import javax.lang.model.element.Modifier.*
import kotlin.math.roundToInt

@KMixin<AdvancementsScreen>(Side.Client)
abstract class ResizableAdvancementsScreen(@Origin private val screen: AdvancementsScreen) {

    @Extension
    val windowLeft: Int get() = leftPos

    @Extension
    val windowTop: Int get() = topPos

    @Extension
    val windowWidth: Int
        get() = Mth.clampedLerp(widthRatio, minWindowWidth.toFloat(), maxWindowWidth.toFloat()).roundToInt().toEven()

    @Extension
    val windowHeight: Int
        get() = Mth.clampedLerp(heightRatio, minWindowHeight.toFloat(), maxWindowHeight.toFloat()).roundToInt().toEven()

    @Extension
    val windowRight: Int get() = windowLeft + windowWidth

    @Extension
    val windowBottom: Int get() = windowTop + windowHeight

    @Extension
    val treeLeft: Int get() = windowLeft + Tree.HORIZONTAL_MARGIN

    @Extension
    val treeTop: Int get() = windowTop + Tree.TOP_MARGIN

    @Extension
    val treeWidth: Int get() = windowWidth - Tree.HORIZONTAL_MARGIN * 2

    @Extension
    val treeHeight: Int get() = windowHeight - Tree.TOP_MARGIN - Tree.BOTTOM_MARGIN

    @Extension
    val treeRight: Int get() = windowRight - Tree.HORIZONTAL_MARGIN

    @Extension
    val treeBottom: Int get() = windowBottom - Tree.BOTTOM_MARGIN

    @Extension
    val resizeRatio: Float get() = ((widthRatio + heightRatio) / 2f).coerceIn(0f, 1f)

    @Extension
    val isResized: Boolean get() = windowWidth > minWindowWidth || windowHeight > minWindowHeight

    private val minWindowWidth get() = Window.WIDTH
    private val maxWindowWidth get() = maxWindowDimension(screen.width, Tab.HORIZONTAL_PROTRUSION, minWindowWidth)

    private val minWindowHeight get() = Window.HEIGHT
    private val maxWindowHeight get() = maxWindowDimension(screen.height, Tab.VERTICAL_PROTRUSION, minWindowHeight)

    private var widthRatio = savedWidthRatio
    private var heightRatio = savedHeightRatio
    private var isDraggingResize = false
    private var dragStartX = 0.0
    private var dragStartY = 0.0
    private var dragStartWidth = 0
    private var dragStartHeight = 0

    @WrapMethod(method = ["mouseClicked(Lnet/minecraft/client/input/MouseButtonEvent;Z)Z"])
    fun startResizing(event: MouseButtonEvent, doubleClick: Boolean, op: Op<Boolean>): Boolean {
        if (isInResizeCorner(event.x.toInt(), event.y.toInt())) {
            if (doubleClick) {
                val targetRatio = if (resizeRatio >= 0.5f) 0f else 1f
                widthRatio = targetRatio
                heightRatio = targetRatio
                repositionElements()
            } else {
                isDraggingResize = true
                dragStartX = event.x
                dragStartY = event.y
                dragStartWidth = windowWidth
                dragStartHeight = windowHeight
            }
            return true
        }
        return op(event, doubleClick)
    }

    @WrapMethod(method = ["mouseDragged(Lnet/minecraft/client/input/MouseButtonEvent;DD)Z"])
    fun updateResizing(event: MouseButtonEvent, dx: Double, dy: Double, op: Op<Boolean>): Boolean {
        if (!isDraggingResize) {
            return op(event, dx, dy)
        }
        val prevWidth = windowWidth
        val prevHeight = windowHeight
        val widthRange = maxWindowWidth - minWindowWidth
        if (widthRange > 0) {
            val deltaX = event.x - dragStartX
            val targetWidth = (deltaX + dragStartWidth + deltaX).roundToInt().toFloat()
            widthRatio = ((targetWidth - minWindowWidth) / widthRange).coerceIn(0f, 1f)
        }
        val heightRange = maxWindowHeight - minWindowHeight
        if (heightRange > 0) {
            val deltaY = event.y - dragStartY
            val targetHeight = (deltaY + dragStartHeight + deltaY).roundToInt().toFloat()
            heightRatio = ((targetHeight - minWindowHeight) / heightRange).coerceIn(0f, 1f)
        }
        if (windowWidth != prevWidth || windowHeight != prevHeight) {
            repositionElements()
        }
        return true
    }

    @WrapMethod(method = ["mouseReleased(Lnet/minecraft/client/input/MouseButtonEvent;)Z"])
    fun stopResizing(event: MouseButtonEvent, op: Op<Boolean>): Boolean {
        if (isDraggingResize) {
            isDraggingResize = false
            return true
        }
        return op(event)
    }

    @WrapMethod(method = ["repositionElements()V"])
    fun updateLayout(op: Op<Unit>) {
        op()
        val presentTabTypes = tabs.values.mapTo(EnumSet.noneOf(AdvancementTabType::class.java)) { it.type }
        val leftTabsWidth = if (AdvancementTabType.LEFT in presentTabTypes) Tab.HORIZONTAL_PROTRUSION else 0
        val topTabsHeight = if (AdvancementTabType.ABOVE in presentTabTypes) Tab.VERTICAL_PROTRUSION else 0
        val rightTabsWidth = if (AdvancementTabType.RIGHT in presentTabTypes) Tab.HORIZONTAL_PROTRUSION else 0
        val bottomTabsHeight = if (AdvancementTabType.BELOW in presentTabTypes) Tab.VERTICAL_PROTRUSION else 0
        val clearance = 1
        val leftEdge = windowLeft - leftTabsWidth - clearance
        val topEdge = windowTop - topTabsHeight - clearance
        val rightEdge = windowRight + rightTabsWidth + clearance
        val bottomEdge = windowBottom + bottomTabsHeight + clearance
        val windowBounds = ScreenRectangle(leftEdge, topEdge, rightEdge - leftEdge, bottomEdge - topEdge)
        layout.visitWidgets { it.visible = !it.rectangle.intersects(windowBounds) }
        tabs.values.forEach { it.clampScroll() }
    }

    @WrapMethod(method = ["removed()V"])
    fun saveSizeOnClose(op: Op<Unit>) {
        savedWidthRatio = widthRatio
        savedHeightRatio = heightRatio
        op()
    }

    @WrapOperation(
        method = ["extractWindow(Lnet/minecraft/client/gui/GuiGraphicsExtractor;II)V"],
        at = [At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blit(Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIFFIIII)V",
        )]
    )
    context(
        @Local(argsOnly = true, name = ["mouseX"]) mouseX: Int,
        @Local(argsOnly = true, name = ["mouseY"]) mouseY: Int,
    )
    fun renderWindow(
        graphics: GuiGraphicsExtractor,
        renderPipeline: RenderPipeline,
        texture: Identifier,
        x: Int, y: Int,
        u: Float, v: Float,
        width: Int, height: Int,
        textureWidth: Int, textureHeight: Int,
        op: Op<Unit>
    ) {
        graphics.blitNineSlicedSprite(
            renderPipeline,
            AdvancementsScreenTexture.SPRITE,
            AdvancementsScreenTexture.NINE_SLICE,
            x, y,
            windowWidth, windowHeight,
            CommonColors.WHITE
        )
        drawResizeGrip(graphics, mouseX, mouseY)
    }

    private fun drawResizeGrip(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        val isHoveringOrDragging = isDraggingResize || isInResizeCorner(mouseX, mouseY)
        val topPixel = if (isHoveringOrDragging) ReusablePixel.HIGHLIGHT else ReusablePixel.SHADOW
        val bottomPixel = if (isHoveringOrDragging) ReusablePixel.SHADOW else ReusablePixel.HIGHLIGHT
        val cx = windowRight - Window.BEVEL_SIZE - 3
        val cy = windowBottom - Window.BEVEL_SIZE - 3
        (0..2).forEach { shift ->
            val px = cx - shift
            val py = cy - (2 - shift)
            topPixel.draw(graphics, px, py)
            bottomPixel.draw(graphics, px + 1, py + 1)
        }
        if (isHoveringOrDragging) {
            graphics.requestCursor(RESIZE_NWSE)
        }
    }

    private fun isInResizeCorner(x: Int, y: Int): Boolean =
        x in treeRight..<(windowRight - Window.BEVEL_SIZE) && y in treeBottom..<(windowBottom - Window.BEVEL_SIZE)

    @ModifyExpressionValue(
        method = [
            "repositionElements()V",
            "mouseClicked(Lnet/minecraft/client/input/MouseButtonEvent;Z)Z",
        ],
        at = [At(value = "CONSTANT", args = ["intValue=${Window.WIDTH}"])]
    )
    fun modifyWindowWidth(original: Int) = windowWidth

    @ModifyExpressionValue(
        method = [
            "repositionElements()V",
            "mouseClicked(Lnet/minecraft/client/input/MouseButtonEvent;Z)Z",
        ],
        at = [At(value = "CONSTANT", args = ["intValue=${Window.HEIGHT}"])]
    )
    fun modifyWindowHeight(original: Int) = windowHeight

    @ModifyExpressionValue(
        method = ["extractInside(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V"],
        at = [At(value = "CONSTANT", args = ["intValue=${Tree.WIDTH}"])]
    )
    fun modifyTreeWidth(original: Int) = treeWidth

    @ModifyExpressionValue(
        method = ["extractInside(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V"],
        at = [At(value = "CONSTANT", args = ["intValue=${Tree.HEIGHT}"])]
    )
    fun modifyTreeHeight(original: Int) = treeHeight

    @ModifyExpressionValue(
        method = ["extractInside(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V"],
        at = [At(value = "CONSTANT", args = ["intValue=${Tree.WIDTH / 2}"])]
    )
    fun modifyTreeCenterX(original: Int) = treeWidth / 2

    @ModifyExpressionValue(
        method = ["extractInside(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V"],
        at = [At(value = "CONSTANT", args = ["intValue=${Tree.HEIGHT / 2}"])]
    )
    fun modifyTreeCenterY(original: Int) = treeHeight / 2

    private fun maxWindowDimension(screenSize: Int, protrusion: Int, minDimension: Int): Int {
        val available = screenSize - (protrusion + FULLSCREEN_PADDING) * 2
        return available.toEven().coerceAtLeast(minDimension)
    }

    @KShadow(PRIVATE, FINAL)
    abstract val layout: HeaderAndFooterLayout

    @KShadow(PRIVATE, FINAL)
    abstract val tabs: Map<AdvancementHolder, AdvancementTab>

    @KShadow(PRIVATE)
    abstract var leftPos: Int

    @KShadow(PRIVATE)
    abstract var topPos: Int

    @KShadow(PROTECTED)
    abstract fun repositionElements()

    companion object {
        private const val FULLSCREEN_PADDING = 4

        private val RESIZE_NWSE = CursorType.createStandardCursor(
            SDLMouse.SDL_SYSTEM_CURSOR_NWSE_RESIZE, "resize_nwse", CursorType.DEFAULT
        )
        private var savedWidthRatio = 1f
        private var savedHeightRatio = 1f
    }
}

@KMixin<AdvancementTab>(Side.Client)
abstract class ResizableAdvancementTab {

    private val advancementsScreen get() = getScreen()

    @ModifyExpressionValue(
        method = [
            "tick(II)V",
            "extractContents(Lnet/minecraft/client/gui/GuiGraphicsExtractor;II)V",
            "extractTooltips(Lnet/minecraft/client/gui/GuiGraphicsExtractor;II)V",
            "scroll(DD)V",
            "canScrollHorizontally()Z",
        ],
        at = [At(value = "CONSTANT", args = ["intValue=${Tree.WIDTH}"])]
    )
    fun modifyTreeWidth(original: Int): Int = advancementsScreen.treeWidth

    @ModifyExpressionValue(
        method = [
            "tick(II)V",
            "extractContents(Lnet/minecraft/client/gui/GuiGraphicsExtractor;II)V",
            "extractTooltips(Lnet/minecraft/client/gui/GuiGraphicsExtractor;II)V",
            "scroll(DD)V",
            "canScrollVertically()Z",
        ],
        at = [At(value = "CONSTANT", args = ["intValue=${Tree.HEIGHT}"])]
    )
    fun modifyTreeHeight(original: Int): Int = advancementsScreen.treeHeight

    @ModifyExpressionValue(
        method = ["extractContents(Lnet/minecraft/client/gui/GuiGraphicsExtractor;II)V"],
        at = [At(value = "CONSTANT", args = ["intValue=${Tree.WIDTH / 2}"])]
    )
    fun modifyTreeCenterX(original: Int): Int = advancementsScreen.treeWidth / 2

    @ModifyExpressionValue(
        method = ["extractContents(Lnet/minecraft/client/gui/GuiGraphicsExtractor;II)V"],
        at = [At(value = "CONSTANT", args = ["intValue=${Tree.HEIGHT / 2}"])]
    )
    fun modifyTreeCenterY(original: Int): Int = advancementsScreen.treeHeight / 2

    @ModifyExpressionValue(
        method = ["extractContents(Lnet/minecraft/client/gui/GuiGraphicsExtractor;II)V"],
        at = [At(value = "CONSTANT", args = ["intValue=${AdvancementsScreen.BACKGROUND_TILE_COUNT_X + 1}"])]
    )
    fun modifyBackgroundTileColumns(original: Int): Int =
        advancementsScreen.treeWidth / AdvancementsScreen.BACKGROUND_TILE_WIDTH + 1

    @ModifyExpressionValue(
        method = ["extractContents(Lnet/minecraft/client/gui/GuiGraphicsExtractor;II)V"],
        at = [At(value = "CONSTANT", args = ["intValue=${AdvancementsScreen.BACKGROUND_TILE_COUNT_Y + 1}"])]
    )
    fun modifyBackgroundTileRows(original: Int): Int =
        advancementsScreen.treeHeight / AdvancementsScreen.BACKGROUND_TILE_HEIGHT + 1

    @WrapOperation(
        method = ["tick(II)V"],
        at = [At(value = "INVOKE", target = "Lnet/minecraft/util/Mth;clamp(FFF)F", ordinal = 0)]
    )
    fun smoothFadeIn(value: Float, min: Float, max: Float, op: Op<Float>): Float {
        val distance = max - fade
        val smoothStep = (distance * 0.25f).coerceAtLeast(0.01f)
        val finalValue = Mth.lerp(advancementsScreen.resizeRatio, value, fade + smoothStep)
        return op(finalValue, min, max)
    }

    @WrapOperation(
        method = ["tick(II)V"],
        at = [At(value = "INVOKE", target = "Lnet/minecraft/util/Mth;clamp(FFF)F", ordinal = 1)]
    )
    fun smoothFadeOut(value: Float, min: Float, max: Float, op: Op<Float>): Float {
        val distance = fade - min
        val smoothStep = (distance * 0.1f).coerceAtLeast(0.002f)
        val finalValue = Mth.lerp(advancementsScreen.resizeRatio, value, fade - smoothStep)
        return op(finalValue, min, max)
    }

    @KShadow(PRIVATE)
    abstract val fade: Float

    @KShadow(PUBLIC)
    abstract fun getScreen(): AdvancementsScreen
}

@KMixin<AdvancementTabType>(Side.Client)
abstract class ResizableAdvancementTabType {

    private val advancementsScreen get() = Minecraft.getInstance().gui.screen() as? AdvancementsScreen

    @ModifyExpressionValue(
        method = ["getX(I)I"],
        at = [At(value = "CONSTANT", args = ["intValue=${Window.WIDTH - Tab.OVERLAP}"])]
    )
    fun modifyRightX(original: Int) = advancementsScreen?.let { it.windowWidth - Tab.OVERLAP } ?: original

    @ModifyExpressionValue(
        method = ["getY(I)I"],
        at = [At(value = "CONSTANT", args = ["intValue=${Window.HEIGHT - Tab.OVERLAP}"])]
    )
    fun modifyBelowY(original: Int) = advancementsScreen?.let { it.windowHeight - Tab.OVERLAP } ?: original
}
