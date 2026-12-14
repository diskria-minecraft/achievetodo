package io.github.diskria.achievetodo.qol

import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation
import com.llamalad7.mixinextras.sugar.Cancellable
import com.llamalad7.mixinextras.sugar.Local
import io.github.diskria.achievetodo.BacapLang
import io.github.diskria.achievetodo.extensions.*
import io.github.diskria.lapis.annotations.KMixin
import io.github.diskria.lapis.annotations.Side
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.ChatScreen
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.advancements.AdvancementsScreen
import net.minecraft.client.multiplayer.ClientPacketListener
import net.minecraft.client.player.LocalPlayer
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.CommonComponents
import net.minecraft.network.chat.Component
import net.minecraft.network.protocol.Packet
import net.minecraft.network.protocol.common.ServerboundCustomClickActionPacket
import net.minecraft.resources.Identifier
import org.spongepowered.asm.mixin.injection.At
import java.util.*
import kotlin.jvm.optionals.getOrNull

object FlashAdvancementClickEvent {

    val CUSTOM_ID = Identifier.fromNamespaceAndPath("advancements_explorer", "action/flash_advancement")

    val clickableTip = Component.empty()
        .append(CommonComponents.NEW_LINE)
        .append("-> (").append(BacapLang.clickToView).append(")")
        .withFooterStyle()

    fun create(advancementId: Identifier): ClickEvent.Custom? =
        advancementId.toNbtOrNull(Identifier.CODEC)?.let { ClickEvent.Custom(CUSTOM_ID, Optional.of(it)) }
}

@KMixin<Screen>(Side.Client)
abstract class FlashAdvancementActionClickListener {
    companion object {
        @WrapOperation(
            method = ["defaultHandleGameClickEvent"],
            at = [At(
                value = "INVOKE",
                target = "Lnet/minecraft/client/multiplayer/ClientPacketListener;send(Lnet/minecraft/network/protocol/Packet;)V"
            )]
        )
        context(
            @Local(argsOnly = true, name = ["minecraft"]) minecraft: Minecraft,
            @Local(argsOnly = true, name = ["activeScreen"]) currentScreen: Screen,
            @Local(name = ["player"]) player: LocalPlayer,
            @Cancellable cancel: Cancel
        )
        fun onFlashAdvancementActionClick(connection: ClientPacketListener, packet: Packet<*>, op: Op<Unit>) {
            if (packet !is ServerboundCustomClickActionPacket || packet.id != FlashAdvancementClickEvent.CUSTOM_ID) {
                return op(connection, packet)
            }
            val advancementId = packet.payload.getOrNull()?.decodeOrNull(Identifier.CODEC) ?: return cancel()
            val clientAdvancements = player.connection.advancements
            val advancementProgress = clientAdvancements.getProgressFor(advancementId)
            val returnScreen = if (currentScreen is ChatScreen) null else currentScreen
            val advancementsScreen = AdvancementsScreen(clientAdvancements, returnScreen)
            minecraft.gui.setScreen(advancementsScreen)
            val flashingMode = if (advancementProgress?.isDone == true) {
                AdvancementFlashingMode.OBTAINED_STATUS
            } else {
                AdvancementFlashingMode.FRAME
            }
            advancementsScreen.startFlashing(advancementId, flashingMode)
            return cancel()
        }
    }
}
