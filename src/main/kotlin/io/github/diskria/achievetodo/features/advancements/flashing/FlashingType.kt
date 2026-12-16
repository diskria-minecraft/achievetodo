package io.github.diskria.achievetodo.features.advancements.flashing

import com.llamalad7.mixinextras.injector.ModifyReceiver
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition
import io.github.diskria.lapis.annotations.Extension
import io.github.diskria.lapis.annotations.KMixin
import io.github.diskria.lapis.annotations.Side
import net.minecraft.advancements.AdvancementType
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.GuiPipeline
import net.minecraft.client.gui.screens.advancements.AdvancementWidget
import net.minecraft.client.gui.screens.advancements.AdvancementWidgetType
import net.minecraft.resources.Identifier
import org.spongepowered.asm.mixin.injection.At

enum class FlashingType(
    val blinksCount: Int,
    val poseTicks: Int,
) {
    FRAME(blinksCount = 5, poseTicks = 4),
    OBTAINED_STATUS(blinksCount = 7, poseTicks = 3);

    val totalTicks get() = blinksCount * 2 * poseTicks

    fun isBlinkPose(remainingTicks: Int) = (remainingTicks / poseTicks) % 2 != 0
}

@KMixin<AdvancementWidget>(Side.Client)
abstract class FlashingRenderer {

    @Extension
    var activeFlashingType: FlashingType? = null

    @Extension
    var isFlashingInBlinkPose: Boolean = false

    @WrapWithCondition(
        method = ["extractRenderState"],
        at = [At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blitSprite(Lnet/minecraft/client/gui/GuiPipeline;Lnet/minecraft/resources/Identifier;IIII)V"
        )]
    )
    fun blinkFrame(
        graphics: GuiGraphicsExtractor,
        pipeline: GuiPipeline,
        texture: Identifier,
        x: Int, y: Int,
        width: Int, height: Int,
    ) = !(activeFlashingType == FlashingType.FRAME && isFlashingInBlinkPose)

    @ModifyReceiver(
        method = ["extractRenderState"],
        at = [At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/screens/advancements/AdvancementWidgetType;frameSprite(Lnet/minecraft/advancements/AdvancementType;)Lnet/minecraft/resources/Identifier;"
        )]
    )
    fun blinkObtainedStatus(original: AdvancementWidgetType, advancementType: AdvancementType): AdvancementWidgetType =
        if (activeFlashingType == FlashingType.OBTAINED_STATUS && isFlashingInBlinkPose) {
            AdvancementWidgetType.UNOBTAINED
        } else {
            original
        }
}
