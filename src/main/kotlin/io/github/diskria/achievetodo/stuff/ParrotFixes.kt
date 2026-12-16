package io.github.diskria.achievetodo.stuff

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation
import io.github.diskria.achievetodo.extensions.Op
import io.github.diskria.achievetodo.extensions.invoke
import io.github.diskria.lapis.annotations.KMixin
import io.github.diskria.lapis.annotations.KShadow
import io.github.diskria.lapis.annotations.Side
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.multiplayer.ClientPacketListener
import net.minecraft.core.BlockPos
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket
import net.minecraft.util.Mth
import net.minecraft.world.entity.animal.parrot.Parrot
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.phys.AABB
import org.objectweb.asm.Opcodes
import org.spongepowered.asm.mixin.injection.At
import javax.lang.model.element.Modifier.PRIVATE

// because i <3 parrots
@KMixin<Parrot>(Side.Common)
abstract class ParrotFlapPrecisionFix {
    @WrapOperation(
        method = ["calculateFlapping"],
        at = [At(
            value = "FIELD",
            target = "Lnet/minecraft/world/entity/animal/parrot/Parrot;flap:F",
            opcode = Opcodes.PUTFIELD
        )]
    )
    fun Parrot.normalizeFlapPhase(instance: Parrot, newValue: Float, op: Op<Unit>) {
        if (newValue >= Mth.TWO_PI) {
            oFlap -= Mth.TWO_PI
            op(instance, newValue - Mth.TWO_PI)
        } else {
            op(instance, newValue)
        }
    }
}

@KMixin<ClientPacketListener>(Side.Client)
abstract class JukeboxNoteParticleDanceFix {

    @WrapMethod(method = ["handleParticleEvent"])
    fun wrapHandleParticleEvent(packet: ClientboundLevelParticlesPacket, op: Op<Unit>) {
        op(packet)
        if (packet.particle.type == ParticleTypes.NOTE) {
            val pos = BlockPos.containing(packet.x, packet.y - 1.0, packet.z)
            if (level.getBlockState(pos).`is`(Blocks.JUKEBOX)) {
                val area = AABB(
                    pos.x - 3.0, pos.y - 3.0, pos.z - 3.0,
                    pos.x + 4.0, pos.y + 4.0, pos.z + 4.0,
                )
                level.getEntitiesOfClass(Parrot::class.java, area) { parrot ->
                    if (pos.closerToCenterThan(parrot.position(), PARTY_RADIUS)) {
                        parrot.setRecordPlayingNearby(pos, true)
                    }
                    false
                }
            }
        }
    }

    @KShadow(PRIVATE)
    abstract val level: ClientLevel

    companion object {
        private const val PARTY_RADIUS = 3.46
    }
}
