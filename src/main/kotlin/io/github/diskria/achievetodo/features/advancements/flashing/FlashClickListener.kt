package io.github.diskria.achievetodo.features.advancements.flashing

import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation
import com.llamalad7.mixinextras.sugar.Cancellable
import com.llamalad7.mixinextras.sugar.Local
import io.github.diskria.achievetodo.extensions.Cancel
import io.github.diskria.achievetodo.extensions.Op
import io.github.diskria.achievetodo.extensions.getProgressFor
import io.github.diskria.achievetodo.extensions.invoke
import io.github.diskria.lapis.annotations.KMixin
import io.github.diskria.lapis.annotations.Side
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.ChatScreen
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.advancements.AdvancementsScreen
import net.minecraft.client.player.LocalPlayer
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.protocol.common.ServerboundCustomClickActionPacket
import net.minecraft.resources.Identifier
import org.spongepowered.asm.mixin.injection.At
import java.util.*

@KMixin<Screen>(Side.Client)
abstract class FlashClickListener {
    companion object {
        @WrapOperation(
            method = ["defaultHandleGameClickEvent"],
            at = [At(
                value = "NEW",
                target = "(Lnet/minecraft/resources/Identifier;Ljava/util/Optional;)Lnet/minecraft/network/protocol/common/ServerboundCustomClickActionPacket;"
            )]
        )
        context(
            @Local(argsOnly = true, name = ["minecraft"]) minecraft: Minecraft,
            @Local(argsOnly = true, name = ["activeScreen"]) currentScreen: Screen?,
            @Local(name = ["player"]) player: LocalPlayer,
            @Local(name = ["custom"]) custom: ClickEvent.Custom,
            @Cancellable cancel: Cancel
        )
        fun onFlashClick(
            id: Identifier,
            payload: Optional<*>,
            op: Op<ServerboundCustomClickActionPacket>
        ): ServerboundCustomClickActionPacket? {
            val advancementId = FlashAdvancementClickEvent.parse(custom) ?: return op(id, payload)
            val clientAdvancements = player.connection.advancements
            val returnScreen = if (currentScreen is ChatScreen) null else currentScreen
            val advancementsScreen = AdvancementsScreen(clientAdvancements, returnScreen)
            minecraft.gui.setScreen(advancementsScreen)
            val flashingMode = if (clientAdvancements.getProgressFor(advancementId)?.isDone == true) {
                FlashingType.OBTAINED_STATUS
            } else {
                FlashingType.FRAME
            }
            advancementsScreen.startFlashing(advancementId, flashingMode)
            cancel()
            return null
        }
    }
}
