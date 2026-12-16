package io.github.diskria.achievetodo.features.advancements.fog

import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation
import com.llamalad7.mixinextras.sugar.Local
import io.github.diskria.achievetodo.extensions.Op
import io.github.diskria.achievetodo.extensions.invoke
import io.github.diskria.achievetodo.extensions.isDisplayable
import io.github.diskria.achievetodo.extensions.visibleDisplay
import io.github.diskria.lapis.annotations.KMixin
import io.github.diskria.lapis.annotations.KShadow
import io.github.diskria.lapis.annotations.MappingName
import io.github.diskria.lapis.annotations.Side
import net.minecraft.advancements.AdvancementHolder
import net.minecraft.advancements.AdvancementNode
import net.minecraft.network.protocol.Packet
import net.minecraft.resources.Identifier
import net.minecraft.server.PlayerAdvancements
import net.minecraft.server.network.ServerGamePacketListenerImpl
import net.minecraft.world.item.ItemStackTemplate
import org.spongepowered.asm.mixin.injection.At
import javax.lang.model.element.Modifier.FINAL
import javax.lang.model.element.Modifier.PRIVATE

@KMixin<PlayerAdvancements>(Side.Common)
abstract class ServerFogRevealingTracker {

    @WrapOperation(
        method = ["flushDirty"],
        at = [At(
            value = "INVOKE",
            target = "Lnet/minecraft/server/network/ServerGamePacketListenerImpl;send(Lnet/minecraft/network/protocol/Packet;)V"
        )]
    )
    context(
        @Local(name = ["added"]) addedNodes: Set<AdvancementNode>,
        @Local(name = ["removed"]) removedNodeIds: Set<Identifier>,
    )
    fun sendFogUpdate(connection: ServerGamePacketListenerImpl, packet: Packet<*>, op: Op<Unit>) {
        val tree = connection.player.level().server.advancements.tree()
        val nodesToCheck = buildSet {
            addedNodes.forEach { node ->
                if (!node.isDisplayable) return@forEach
                add(node)
                node.parent()?.let { parent ->
                    if (parent.isRevealed) add(parent)
                }
            }
            removedNodeIds.forEach { id ->
                val node = tree[id] ?: return@forEach
                if (!node.isDisplayable) return@forEach
                node.parent()?.let { parent ->
                    if (parent.isRevealed) add(parent)
                }
            }
        }
        val removed = removedNodeIds.filterTo(mutableSetOf()) { id ->
            val node = tree[id] ?: return@filterTo true
            node.isDisplayable && node.children().any { it.isDisplayable }
        }
        val addedTaskHints = mutableMapOf<Identifier, List<FogHint>>()
        nodesToCheck.forEach { node ->
            val id = node.holder().id
            val hints = node.children().mapNotNull { child ->
                if (child.isRevealed) return@mapNotNull null
                val childDisplay = child.visibleDisplay ?: return@mapNotNull null
                if (childDisplay.hidden) return@mapNotNull null
                FogHint(childDisplay.icon, child.x(), child.y())
            }
            if (hints.isNotEmpty()) {
                addedTaskHints[id] = hints
                removed.remove(id)
            } else if (node !in addedNodes || node.isRoot) {
                removed.add(id)
            }
        }
        val addedRootHints = mutableMapOf<Identifier, ItemStackTemplate>()
        if (isFirstPacket) {
            tree.roots().forEach { root ->
                if (root.isRevealed) return@forEach
                val display = root.visibleDisplay ?: return@forEach
                if (display.hidden) return@forEach
                addedRootHints[root.holder().id] = display.icon
            }
        } else {
            removedNodeIds.forEach { id ->
                val node = tree[id] ?: return@forEach
                if (node.isTask) return@forEach
                val display = node.visibleDisplay ?: return@forEach
                if (display.hidden) return@forEach
                addedRootHints[id] = display.icon
            }
        }
        if (isFirstPacket || addedTaskHints.isNotEmpty() || addedRootHints.isNotEmpty() || removed.isNotEmpty()) {
            context(connection.player) {
                ClientboundUpdateAdvancementsFogPayload.Server.send(
                    reset = isFirstPacket,
                    addedRootHints = addedRootHints,
                    addedTaskHints = addedTaskHints,
                    removed = removed,
                )
            }
        }
        op(connection, packet)
    }

    @KShadow(PRIVATE)
    abstract val isFirstPacket: Boolean

    @MappingName("visible")
    @KShadow(PRIVATE, FINAL)
    abstract val revealed: Set<AdvancementHolder>

    private val AdvancementNode.isRevealed get() = holder() in revealed
}
