package io.github.diskria.achievetodo.qol

import com.llamalad7.mixinextras.injector.ModifyExpressionValue
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation
import com.llamalad7.mixinextras.sugar.Local
import com.mojang.blaze3d.platform.InputConstants
import com.mojang.blaze3d.platform.cursor.CursorType
import com.mojang.blaze3d.platform.cursor.CursorTypes
import io.github.diskria.achievetodo.AchieveToDoMod
import io.github.diskria.achievetodo.extensions.Op
import io.github.diskria.achievetodo.extensions.invoke
import io.github.diskria.achievetodo.qol.AdvancementsScreenTexture.Tab
import io.github.diskria.achievetodo.qol.AdvancementsScreenTexture.Tree
import io.github.diskria.achievetodo.qol.AdvancementsScreenTexture.Widget
import io.github.diskria.achievetodo.utils.minecraft
import io.github.diskria.achievetodo.utils.screen
import io.github.diskria.lapis.annotations.*
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.GuiPipeline
import net.minecraft.client.gui.screens.advancements.AdvancementTab
import net.minecraft.client.gui.screens.advancements.AdvancementTabType
import net.minecraft.client.gui.screens.advancements.AdvancementTabType.*
import net.minecraft.client.gui.screens.advancements.AdvancementWidget
import net.minecraft.client.gui.screens.advancements.AdvancementsScreen
import net.minecraft.resources.Identifier
import net.minecraft.util.Mth
import org.objectweb.asm.Opcodes
import org.spongepowered.asm.mixin.injection.At
import org.spongepowered.asm.mixin.injection.ModifyVariable
import javax.lang.model.element.Modifier.FINAL
import javax.lang.model.element.Modifier.PRIVATE

@KMixin<AdvancementsScreen>(Side.Client)
abstract class AdvancementsScreenFixes {

    @WrapOperation(
        method = ["mouseScrolled(DDDD)Z"],
        at = [At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/screens/advancements/AdvancementTab;scroll(DD)V"
        )]
    )
    fun AdvancementsScreen.horizontalScrollByShift(tab: AdvancementTab, x: Double, y: Double, op: Op<Unit>) =
        if (minecraft.hasShiftDown()) op(tab, y, 0.0) else op(tab, x, y)

    @ModifyExpressionValue(
        method = ["extractWindow"],
        at = [At(
            value = "INVOKE",
            target = "Ljava/util/Map;values()Ljava/util/Collection;",
            ordinal = 0
        )]
    )
    fun sortTabsRender(tabs: Collection<AdvancementTab>): Collection<AdvancementTab> {
        val selected = selectedTab
        return tabs.sortedWith(compareBy<AdvancementTab> { it === selected }.thenBy { it.type.isVertical })
    }

    @WrapMethod(method = ["extractRenderState"])
    fun debugAltPixelCursor(graphics: GuiGraphicsExtractor, op: Op<Unit>) {
        op(graphics)
        if (!AchieveToDoMod.DEBUG) return
        if (!InputConstants.isKeyDown(InputConstants.KEY_F24)) return
        val mouseX = graphics.mouseX()
        val mouseY = graphics.mouseY()
        val hue = (System.currentTimeMillis() % 1500L) / 1500f
        val color = 0xFF000000.toInt() or Mth.hsvToRgb(hue, 1f, 1f)
        graphics.nextStratum()
        graphics.fill(mouseX, mouseY, mouseX + 1, mouseY + 1, color)
    }

    @KShadow(PRIVATE)
    abstract val selectedTab: AdvancementTab?
}

@KMixin<AdvancementTab>(Side.Client)
abstract class AdvancementTabFixes {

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
        op(minX, widget.x + Widget.TitleBox.CAP_WIDTH + widget.frameSpritePadH - Tree.PADDING)

    @WrapOperation(
        method = ["addWidget"],
        at = [At(value = "INVOKE", target = "Ljava/lang/Math;max(II)I", ordinal = 0)]
    )
    context(
        @Local(argsOnly = true, name = ["widget"]) widget: AdvancementWidget,
    )
    fun fixVisualMaxX(maxX: Int, x1: Int, op: Op<Int>) =
        op(maxX, widget.x + Widget.TitleBox.CAP_WIDTH + Widget.FRAME_SIZE - widget.frameSpritePadH + Tree.PADDING)

    @WrapOperation(
        method = ["addWidget"],
        at = [At(value = "INVOKE", target = "Ljava/lang/Math;min(II)I", ordinal = 1)]
    )
    context(
        @Local(argsOnly = true, name = ["widget"]) widget: AdvancementWidget,
    )
    fun fixVisualMinY(minY: Int, y0: Int, op: Op<Int>) =
        op(minY, widget.y + widget.frameSpritePadV - Tree.PADDING)

    @WrapOperation(
        method = ["addWidget"],
        at = [At(value = "INVOKE", target = "Ljava/lang/Math;max(II)I", ordinal = 1)]
    )
    context(
        @Local(argsOnly = true, name = ["widget"]) widget: AdvancementWidget,
    )
    fun fixVisualMaxY(maxY: Int, y1: Int, op: Op<Int>) =
        op(maxY, widget.y + Widget.FRAME_SIZE - widget.frameSpritePadV + Tree.PADDING)

    @WrapWithCondition(
        method = ["extractTab"],
        at = [At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;requestCursor(Lcom/mojang/blaze3d/platform/cursor/CursorType;)V"
        )]
    )
    fun fixVanillaPointerCheckDRY(graphics: GuiGraphicsExtractor, cursor: CursorType) = false

    @WrapMethod(method = ["extractTab"])
    fun AdvancementTab.reusePointerCheck(
        graphics: GuiGraphicsExtractor,
        xo: Int, yo: Int,
        selected: Boolean,
        op: Op<Unit>
    ) {
        op(graphics, xo, yo, selected)
        if (selected) return
        val hovered = isMouseOver(
            screen.windowLeft, screen.windowTop,
            graphics.mouseX().toDouble(), graphics.mouseY().toDouble(),
        )
        if (hovered) {
            graphics.requestCursor(CursorTypes.POINTING_HAND)
        }
    }

    @KShadow(PRIVATE)
    abstract val minX: Int

    @KShadow(PRIVATE)
    abstract val minY: Int
}

@KMixin<AdvancementTabType>(Side.Client)
abstract class AdvancementTabTypeFixes(@Origin private val type: AdvancementTabType) {

    private val advancementsScreen get() = Minecraft.getInstance().gui.screen() as? AdvancementsScreen

    private val overlapOffset by lazy {
        when (type) {
            LEFT -> Tab.OVERLAP to 0
            ABOVE -> 0 to Tab.OVERLAP
            RIGHT -> -Tab.OVERLAP to 0
            BELOW -> 0 to -Tab.OVERLAP
        }
    }

    @WrapMethod(method = ["isMouseOver"])
    fun fixMouseOverCheck(
        xo: Int, xy: Int,
        index: Int,
        mouseX: Double, mouseY: Double,
        op: Op<Boolean>
    ): Boolean {
        val screen = advancementsScreen ?: return op(xo, xy, index, mouseX, mouseY)
        val isOutsideWindow = when (type) {
            LEFT -> mouseX < screen.windowLeft
            ABOVE -> mouseY < screen.windowTop
            RIGHT -> mouseX >= screen.windowRight
            BELOW -> mouseY >= screen.windowBottom
        }
        if (!isOutsideWindow) return false
        val (dx, dy) = overlapOffset
        val tabMinX = xo + dx + type.getX(index)
        val tabMinY = xy + dy + type.getY(index)
        val adjustedMouseX = if (mouseX == tabMinX.toDouble()) mouseX + 1e-6 else mouseX
        val adjustedMouseY = if (mouseY == tabMinY.toDouble()) mouseY + 1e-6 else mouseY
        return op(xo + dx, xy + dy, index, adjustedMouseX, adjustedMouseY)
    }

    @WrapOperation(
        method = ["extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIZI)V"],
        at = [At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blitSprite(Lnet/minecraft/client/gui/GuiPipeline;Lnet/minecraft/resources/Identifier;IIII)V",
        )]
    )
    context(
        @Local(name = ["sprites"]) sprites: Sprites,
    )
    fun fixSpriteAlignment(
        graphics: GuiGraphicsExtractor,
        pipeline: GuiPipeline,
        texture: Identifier,
        x: Int, y: Int,
        width: Int, height: Int,
        op: Op<Unit>
    ) {
        val screen = advancementsScreen
        val finalTexture = if (screen?.isResized == true) {
            val isVertical = type.isVertical
            val tabStart = if (isVertical) x else y
            val tabEnd = tabStart + if (isVertical) width else height
            val windowStart = if (isVertical) screen.windowLeft else screen.windowTop
            val windowEnd = if (isVertical) screen.windowRight else screen.windowBottom
            when {
                tabStart == windowStart -> sprites.first
                tabEnd == windowEnd -> sprites.last
                else -> sprites.middle
            }
        } else texture
        op(graphics, pipeline, finalTexture, x, y, width, height)
    }
}

@KMixin<AdvancementWidget>(Side.Client)
abstract class AdvancementWidgetFixes {

    @Extension
    var forceShowTooltipBelowRight: Boolean = false

    @WrapOperation(
        method = ["extractConnectivity"],
        at = [
            At(
                value = "INVOKE",
                target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;horizontalLine(IIII)V",
                ordinal = 0
            ),
            At(
                value = "INVOKE",
                target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;horizontalLine(IIII)V",
                ordinal = 2
            ),
        ]
    )
    fun fixConnectivityBorderCorner(
        graphics: GuiGraphicsExtractor,
        x0: Int, x1: Int,
        y: Int,
        color: Int,
        op: Op<Unit>
    ) = op(graphics, x0 + 1, x1, y, color)

    @ModifyVariable(
        method = ["extractHover(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIFIII)V"],
        name = ["topSide"], at = [At("STORE")]
    )
    context(
        @Local(name = ["titleTop"]) titleTop: Int,
        @Local(name = ["titleBarBottom"]) titleBottom: Int,
        @Local(name = ["descriptionHeight"]) descriptionHeight: Int,
    )
    fun AdvancementWidget.findOptimalTooltipVerticalDirection(original: Boolean): Boolean {
        val showAbove = if (forceShowTooltipBelowRight) {
            false
        } else {
            val screen = screen ?: return original
            val belowEdge = titleBottom + descriptionHeight
            val aboveEdge = titleTop - descriptionHeight
            val treeBottom = screen.treeHeight
            val treeTop = 0
            // No extra clearance needed: the title box already has built-in vertical padding within its sprite bounds
            val clearance = 0
            when {
                belowEdge <= treeBottom - clearance -> false
                aboveEdge >= treeTop + clearance -> true
                else -> {
                    val screenTop = -screen.treeTop
                    val screenBottom = screenTop + screen.height
                    when {
                        belowEdge <= screenBottom - clearance -> false
                        aboveEdge >= screenTop + clearance -> true
                        else -> screenTop - aboveEdge < belowEdge - screenBottom
                    }
                }
            }
        }
        return showAbove
    }

    @ModifyVariable(
        method = ["extractHover(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIFIII)V"],
        name = ["leftSide"], at = [At("STORE")]
    )
    context(
        @Local(argsOnly = true, name = ["xo"]) scrollX: Int,
    )
    fun AdvancementWidget.findOptimalTooltipHorizontalDirection(original: Boolean): Boolean {
        val showLeft = if (forceShowTooltipBelowRight) {
            false
        } else {
            val screen = screen ?: return original
            val treeX = scrollX + x
            val rightEdge = treeX + width
            val leftEdge = treeX - width + Widget.TitleBox.CAP_WIDTH + Widget.FRAME_SIZE + Widget.TitleBox.TEXT_GAP
            val treeRight = screen.treeWidth
            val treeLeft = 0
            val clearance = Widget.TitleBox.VERTICAL_PADDING
            when {
                rightEdge <= treeRight - clearance -> false
                leftEdge >= treeLeft + clearance -> true
                else -> {
                    val screenLeft = -screen.treeLeft
                    val screenRight = screenLeft + screen.width
                    when {
                        rightEdge <= screenRight - clearance -> false
                        leftEdge >= screenLeft + clearance -> true
                        else -> screenLeft - leftEdge < rightEdge - screenRight
                    }
                }
            }
        }
        return showLeft
    }

    @ModifyExpressionValue(
        method = ["extractHover(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIFIII)V"],
        at = [At(value = "CONSTANT", args = ["intValue=200"])]
    )
    fun AdvancementWidget.fixTooltipProgressBarWidth(original: Int) = width

    @ModifyExpressionValue(
        method = ["isMouseOver(IIII)Z"],
        at = [At(
            value = "FIELD",
            target = "Lnet/minecraft/client/gui/screens/advancements/AdvancementWidget;x:I",
            opcode = Opcodes.GETFIELD
        )]
    )
    fun AdvancementWidget.fixHitboxFrameX(original: Int) = original + Widget.TitleBox.CAP_WIDTH + frameSpritePadH

    @ModifyExpressionValue(
        method = ["isMouseOver(IIII)Z"],
        at = [At(
            value = "FIELD",
            target = "Lnet/minecraft/client/gui/screens/advancements/AdvancementWidget;y:I",
            opcode = Opcodes.GETFIELD
        )]
    )
    fun AdvancementWidget.fixHitboxFrameY(original: Int) = original + frameSpritePadV

    @ModifyExpressionValue(
        method = ["isMouseOver(IIII)Z"],
        at = [At(value = "CONSTANT", args = ["intValue=${Widget.FRAME_SIZE}"], ordinal = 0)]
    )
    fun AdvancementWidget.fixHitboxFrameWidth(original: Int) = original - frameSpritePadH * 2 - 1

    @ModifyExpressionValue(
        method = ["isMouseOver(IIII)Z"],
        at = [At(value = "CONSTANT", args = ["intValue=${Widget.FRAME_SIZE}"], ordinal = 1)]
    )
    fun AdvancementWidget.fixHitboxFrameHeight(original: Int) = original - frameSpritePadV * 2 - 1

    @KShadow(PRIVATE, FINAL)
    abstract val minecraft: Minecraft
}
