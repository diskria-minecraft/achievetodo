package io.github.diskria.achievetodo.features.advancements.flashing

import com.llamalad7.mixinextras.injector.ModifyExpressionValue
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation
import com.llamalad7.mixinextras.sugar.Local
import io.github.diskria.achievetodo.extensions.*
import io.github.diskria.achievetodo.features.advancements.AdvancementsScreenTexture.Widget
import io.github.diskria.achievetodo.features.advancements.fixes.getWidgetFor
import io.github.diskria.achievetodo.features.advancements.fixes.scrollTo
import io.github.diskria.achievetodo.features.advancements.resize.treeHeight
import io.github.diskria.achievetodo.features.advancements.resize.treeWidth
import io.github.diskria.lapis.annotations.*
import net.minecraft.advancements.AdvancementHolder
import net.minecraft.client.gui.screens.advancements.AdvancementTab
import net.minecraft.client.gui.screens.advancements.AdvancementWidget
import net.minecraft.client.gui.screens.advancements.AdvancementsScreen
import net.minecraft.client.multiplayer.ClientAdvancements
import net.minecraft.resources.Identifier
import org.spongepowered.asm.mixin.injection.At
import javax.lang.model.element.Modifier.FINAL
import javax.lang.model.element.Modifier.PRIVATE

@KMixin<AdvancementsScreen>(Side.Client)
abstract class FlashingLifecycle(@Origin val screen: AdvancementsScreen) {

    @Extension
    var flashingWidget: AdvancementWidget? = null
        private set

    private var flashingTicks = 0

    @Extension
    fun startFlashing(id: Identifier, mode: FlashingType): Boolean {
        stopFlashing()
        val targetTabHolder = advancements.getNode(id)?.root()?.holder() ?: return false
        val targetTab = tabs[targetTabHolder] ?: return false
        val targetWidget = targetTab.getWidgetFor(id) ?: return false
        advancements.setSelectedTab(targetTabHolder, true)
        val centerX = (Widget.FRAME_SIZE - screen.treeWidth) / 2
        val centerY = (Widget.FRAME_SIZE - screen.treeHeight) / 2
        targetTab.scrollTo(
            x = targetWidget.x.toDouble() + Widget.TitleBox.CAP_WIDTH + centerX,
            y = targetWidget.y.toDouble() + centerY
        )
        targetWidget.activeFlashingType = mode
        flashingWidget = targetWidget
        flashingTicks = mode.totalTicks
        return true
    }

    @Extension
    fun stopFlashing() {
        flashingWidget?.activeFlashingType = null
        flashingWidget?.isFlashingInBlinkPose = false
        flashingWidget = null
        flashingTicks = 0
    }

    @WrapMethod(method = ["tick"])
    fun countDownFlashingTicks(op: Op<Unit>) {
        op()
        val mode = flashingWidget?.activeFlashingType ?: return
        if (flashingTicks <= 0) return
        flashingTicks--
        if (flashingTicks > 0) {
            flashingWidget?.isFlashingInBlinkPose = mode.isBlinkPose(flashingTicks)
        } else {
            stopFlashing()
        }
    }

    @WrapOperation(
        method = ["mouseClicked"],
        at = [At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/ClientAdvancements;setSelectedTab(Lnet/minecraft/advancements/AdvancementHolder;Z)V"
        )]
    )
    fun stopFlashingOnTabSwitch(
        advancements: ClientAdvancements,
        tab: AdvancementHolder,
        tellServer: Boolean,
        op: Op<Unit>
    ) {
        stopFlashing()
        op(advancements, tab, tellServer)
    }

    @WrapMethod(method = ["onAdvancementsUpdated"])
    fun restoreOnAdvancementsUpdate(op: Op<Unit>) {
        val oldWidget = flashingWidget
        op()
        if (oldWidget == null || flashingTicks <= 0) return
        val id = oldWidget.advancementId
        val targetTabHolder = advancements.getNode(id)?.root()?.holder() ?: return stopFlashing()
        val targetWidget = tabs[targetTabHolder]?.getWidgetFor(id) ?: return stopFlashing()
        if (selectedTab?.id != targetTabHolder.id) {
            advancements.setSelectedTab(targetTabHolder, true)
        }
        flashingWidget = targetWidget.apply {
            activeFlashingType = oldWidget.activeFlashingType
            isFlashingInBlinkPose = oldWidget.isFlashingInBlinkPose
        }
    }

    @KShadow(PRIVATE, FINAL)
    abstract val advancements: ClientAdvancements

    @KShadow(PRIVATE)
    abstract var selectedTab: AdvancementTab?

    @KShadow(PRIVATE, FINAL)
    abstract val tabs: Map<AdvancementHolder, AdvancementTab>
}

@KMixin<AdvancementTab>(Side.Client)
abstract class FlashingHoverInterceptor {
    @ModifyExpressionValue(
        method = ["tick"],
        at = [At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/screens/advancements/AdvancementWidget;isMouseOver(IIII)Z"
        )]
    )
    context(
        @Local(name = ["widget"]) widget: AdvancementWidget,
    )
    fun AdvancementTab.waitFlashingHovered(original: Boolean): Boolean {
        val flashingId = screen.flashingWidget?.advancement?.id ?: return original
        if (widget.advancementId != flashingId) return false
        if (original) screen.stopFlashing()
        return original
    }
}
