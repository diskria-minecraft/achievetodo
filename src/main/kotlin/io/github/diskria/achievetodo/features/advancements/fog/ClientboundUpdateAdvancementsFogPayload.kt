package io.github.diskria.achievetodo.features.advancements.fog

import io.github.diskria.achievetodo.extensions.listCodecOf
import io.github.diskria.achievetodo.extensions.mapCodecOf
import io.github.diskria.achievetodo.extensions.payloadTypeOf
import io.github.diskria.achievetodo.extensions.setCodecOf
import net.fabricmc.api.EnvType
import net.fabricmc.api.Environment
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking
import net.minecraft.network.codec.ByteBufCodecs
import net.minecraft.network.codec.StreamCodec
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.minecraft.resources.Identifier
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.item.ItemStackTemplate

class ClientboundUpdateAdvancementsFogPayload private constructor(
    private val reset: Boolean,
    private val addedRootHints: Map<Identifier, ItemStackTemplate>,
    private val addedTaskHints: Map<Identifier, List<FogHint>>,
    private val removed: Set<Identifier>,
) : CustomPacketPayload {

    override fun type() = TYPE

    object Server {
        context(player: ServerPlayer)
        fun send(
            reset: Boolean,
            addedRootHints: Map<Identifier, ItemStackTemplate>,
            addedTaskHints: Map<Identifier, List<FogHint>>,
            removed: Set<Identifier>,
        ) {
            if (!ServerPlayNetworking.canSend(player, TYPE)) return
            ServerPlayNetworking.send(
                player,
                ClientboundUpdateAdvancementsFogPayload(reset, addedRootHints, addedTaskHints, removed)
            )
        }
    }

    @Environment(EnvType.CLIENT)
    object Client {
        fun listen(
            action: ClientPlayNetworking.Context.(
                reset: Boolean,
                addedRootHints: Map<Identifier, ItemStackTemplate>,
                addedTaskHints: Map<Identifier, List<FogHint>>,
                removed: Set<Identifier>,
            ) -> Unit
        ) {
            ClientPlayNetworking.registerGlobalReceiver(TYPE) { payload, context ->
                context.action(payload.reset, payload.addedRootHints, payload.addedTaskHints, payload.removed)
            }
        }
    }

    companion object {
        private typealias Payload = ClientboundUpdateAdvancementsFogPayload

        private val TYPE = payloadTypeOf<Payload>()
        private val CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL,
            Payload::reset,
            mapCodecOf(Identifier.STREAM_CODEC to ItemStackTemplate.STREAM_CODEC),
            Payload::addedRootHints,
            mapCodecOf(Identifier.STREAM_CODEC to listCodecOf(FogHint.STREAM_CODEC)),
            Payload::addedTaskHints,
            setCodecOf(Identifier.STREAM_CODEC),
            Payload::removed,
            ::Payload
        )

        fun register() = PayloadTypeRegistry.clientboundPlay().register(TYPE, CODEC)
    }
}
