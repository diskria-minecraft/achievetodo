package io.github.diskria.achievetodo.features.advancements.fog

import net.minecraft.advancements.AdvancementHolder
import net.minecraft.network.codec.ByteBufCodecs
import net.minecraft.network.codec.StreamCodec
import net.minecraft.resources.Identifier
import net.minecraft.world.item.ItemStackTemplate

data class FogHint(val icon: ItemStackTemplate, val x: Float, val y: Float) {
    companion object {
        val STREAM_CODEC = StreamCodec.composite(
            ItemStackTemplate.STREAM_CODEC, FogHint::icon,
            ByteBufCodecs.FLOAT, FogHint::x,
            ByteBufCodecs.FLOAT, FogHint::y,
            ::FogHint
        )

        fun taskIdFor(parentId: Identifier, index: Int) = Identifier.fromNamespaceAndPath(
            ID_NAMESPACE, "$TASK_PATH_PREFIX${parentId.namespace}/${parentId.path}/$index"
        )

        fun rootIdFor(tabId: Identifier) = Identifier.fromNamespaceAndPath(
            ID_NAMESPACE, "$ROOT_PATH_PREFIX${tabId.namespace}/${tabId.path}"
        )

        fun unwrapTabId(rootId: Identifier): Identifier? =
            if (rootId.isFogRootHint) Identifier.tryBySeparator(rootId.path.removePrefix(ROOT_PATH_PREFIX), '/')
            else null
    }
}

private const val ID_NAMESPACE = "advancements_explorer-fog"
private const val TASK_PATH_PREFIX = "task/"
private const val ROOT_PATH_PREFIX = "root/"

val AdvancementHolder.isFogTaskHint get() = id.namespace == ID_NAMESPACE && id.path.startsWith(TASK_PATH_PREFIX)
val AdvancementHolder.isFogRootHint get() = id.isFogRootHint
val Identifier.isFogRootHint get() = namespace == ID_NAMESPACE && path.startsWith(ROOT_PATH_PREFIX)
