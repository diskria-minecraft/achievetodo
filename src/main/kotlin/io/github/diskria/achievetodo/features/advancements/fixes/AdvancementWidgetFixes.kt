package io.github.diskria.achievetodo.features.advancements.fixes

import com.llamalad7.mixinextras.injector.ModifyExpressionValue
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation
import com.llamalad7.mixinextras.sugar.Local
import io.github.diskria.achievetodo.extensions.Op
import io.github.diskria.achievetodo.extensions.invoke
import io.github.diskria.achievetodo.features.advancements.AdvancementsScreenTexture.Widget
import io.github.diskria.achievetodo.features.advancements.frameSpritePadH
import io.github.diskria.achievetodo.features.advancements.frameSpritePadV
import io.github.diskria.achievetodo.features.advancements.resize.treeHeight
import io.github.diskria.achievetodo.features.advancements.resize.treeLeft
import io.github.diskria.achievetodo.features.advancements.resize.treeTop
import io.github.diskria.achievetodo.features.advancements.resize.treeWidth
import io.github.diskria.lapis.annotations.*
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.advancements.AdvancementTab
import net.minecraft.client.gui.screens.advancements.AdvancementWidget
import net.minecraft.client.gui.screens.advancements.AdvancementsScreen
import org.objectweb.asm.Opcodes
import org.spongepowered.asm.mixin.injection.At
import org.spongepowered.asm.mixin.injection.ModifyVariable
import javax.lang.model.element.Modifier.FINAL
import javax.lang.model.element.Modifier.PRIVATE

@KMixin<AdvancementWidget>(Side.Client)
abstract class AdvancementWidgetFixes {

    @Extension
    val screen: AdvancementsScreen?
        get() = tab?.screen ?: Minecraft.getInstance().gui.screen() as? AdvancementsScreen

    @Extension
    var tab: AdvancementTab? = null

    @Extension
    fun clearChildren() {
        children.clear()
    }

    @Extension
    fun resetLocation() {
        x = 0
        y = 0
    }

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

    @KShadow(PRIVATE, FINAL)
    abstract val children: MutableList<AdvancementWidget>

    @Extension
    val parent: AdvancementWidget? get() = parentInternal

    @MappingName("parent")
    @KShadow(PRIVATE)
    abstract val parentInternal: AdvancementWidget?

    @KShadow(PRIVATE, FINAL)
    abstract var x: Int

    @KShadow(PRIVATE, FINAL)
    abstract var y: Int
}
