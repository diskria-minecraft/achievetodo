package io.github.diskria.achievetodo.features.advancements.search

import io.github.diskria.achievetodo.extensions.getProgressFor
import io.github.diskria.achievetodo.extensions.isAbility
import io.github.diskria.achievetodo.extensions.visibleDisplay
import net.minecraft.advancements.AdvancementNode
import net.minecraft.advancements.AdvancementProgress
import net.minecraft.advancements.DisplayInfo
import net.minecraft.client.multiplayer.ClientAdvancements
import net.minecraft.resources.Identifier

data class AdvancementSearchCandidate(
    val id: Identifier,
    val node: AdvancementNode,
    val display: DisplayInfo,
    val progress: AdvancementProgress,
)

fun ClientAdvancements.searchCandidates() = tree().nodes().asSequence().mapNotNull { node ->
    val display = node.visibleDisplay ?: return@mapNotNull null
    if (node.isAbility) return@mapNotNull null
    val advancementId = node.holder().id
    val progress = getProgressFor(advancementId) ?: return@mapNotNull null
    if (display.hidden && !progress.isDone) return@mapNotNull null
    AdvancementSearchCandidate(advancementId, node, display, progress)
}
