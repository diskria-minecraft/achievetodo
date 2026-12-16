package io.github.diskria.achievetodo.features.advancements.fixes

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation
import com.llamalad7.mixinextras.sugar.Local
import io.github.diskria.achievetodo.extensions.Op
import io.github.diskria.achievetodo.extensions.invoke
import io.github.diskria.achievetodo.features.advancements.AdvancementsScreenTexture
import io.github.diskria.achievetodo.features.advancements.isVertical
import io.github.diskria.achievetodo.features.advancements.resize.*
import io.github.diskria.lapis.annotations.KMixin
import io.github.diskria.lapis.annotations.Origin
import io.github.diskria.lapis.annotations.Side
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.GuiPipeline
import net.minecraft.client.gui.screens.advancements.AdvancementTabType
import net.minecraft.client.gui.screens.advancements.AdvancementsScreen
import net.minecraft.resources.Identifier
import org.spongepowered.asm.mixin.injection.At

@KMixin<AdvancementTabType>(Side.Client)
abstract class AdvancementTabTypeFixes(@Origin private val type: AdvancementTabType) {

    private val screen get() = Minecraft.getInstance().gui.screen() as? AdvancementsScreen

    private val overlapOffset by lazy {
        when (type) {
            AdvancementTabType.LEFT -> AdvancementsScreenTexture.Tab.OVERLAP to 0
            AdvancementTabType.ABOVE -> 0 to AdvancementsScreenTexture.Tab.OVERLAP
            AdvancementTabType.RIGHT -> -AdvancementsScreenTexture.Tab.OVERLAP to 0
            AdvancementTabType.BELOW -> 0 to -AdvancementsScreenTexture.Tab.OVERLAP
        }
    }

    @WrapMethod(method = ["isMouseOver"])
    fun fixMouseOverCheck(
        xo: Int, xy: Int,
        index: Int,
        mouseX: Double, mouseY: Double,
        op: Op<Boolean>
    ): Boolean {
        val screen = screen ?: return op(xo, xy, index, mouseX, mouseY)
        val isOutsideWindow = when (type) {
            AdvancementTabType.LEFT -> mouseX < screen.windowLeft
            AdvancementTabType.ABOVE -> mouseY < screen.windowTop
            AdvancementTabType.RIGHT -> mouseX >= screen.windowRight
            AdvancementTabType.BELOW -> mouseY >= screen.windowBottom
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
        @Local(name = ["sprites"]) sprites: AdvancementTabType.Sprites,
    )
    fun fixSpriteAlignment(
        graphics: GuiGraphicsExtractor,
        pipeline: GuiPipeline,
        texture: Identifier,
        x: Int, y: Int,
        width: Int, height: Int,
        op: Op<Unit>
    ) {
        val screen = screen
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
