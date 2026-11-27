package io.github.diskria.achievetodo.qol

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod
import com.mojang.blaze3d.platform.InputConstants
import io.github.diskria.achievetodo.extensions.Op
import io.github.diskria.achievetodo.extensions.invoke
import io.github.diskria.lapis.annotations.KMixin
import io.github.diskria.lapis.annotations.Side
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.advancements.AdvancementsScreen
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.util.CommonColors

@KMixin<AdvancementsScreen>(Side.Client)
abstract class AdvancementsCursorDebugScreen {

    private val pressedButtons = mutableSetOf<Int>()

    @WrapMethod(method = ["extractRenderState"])
    fun renderCursorDebugPixel(
        graphics: GuiGraphicsExtractor,
        mouseX: Int, mouseY: Int,
        deltaTicks: Float,
        op: Op<Unit>
    ) {
        op(graphics, mouseX, mouseY, deltaTicks)
        if (!InputConstants.isKeyDown(InputConstants.KEY_F24)) return
        graphics.nextStratum()
        val color = if (pressedButtons.isNotEmpty()) CommonColors.RED else CYAN
        graphics.fill(mouseX, mouseY, mouseX + 1, mouseY + 1, color)
    }

    @WrapMethod(method = ["mouseClicked(Lnet/minecraft/client/input/MouseButtonEvent;Z)Z"])
    fun trackMousePress(event: MouseButtonEvent, doubleClick: Boolean, op: Op<Boolean>): Boolean {
        pressedButtons.add(event.button())
        return op(event, doubleClick)
    }

    @WrapMethod(method = ["mouseReleased(Lnet/minecraft/client/input/MouseButtonEvent;)Z"])
    fun trackMouseRelease(event: MouseButtonEvent, op: Op<Boolean>): Boolean {
        pressedButtons.remove(event.button())
        return op(event)
    }

    @WrapMethod(method = ["removed()V"])
    fun clearPressedButtons(op: Op<Unit>) {
        pressedButtons.clear()
        op()
    }

    companion object {
        private const val CYAN = 0xFF00FFFF.toInt()
    }
}
