package io.github.diskria.achievetodo.features.advancements.overrides

import io.github.diskria.achievetodo.extensions.capitalized
import net.minecraft.advancements.AdvancementProgress
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.world.item.ItemStackTemplate
import java.util.*

sealed interface RequirementDisplayInfo {

    fun isDone(progress: AdvancementProgress?): Boolean

    data class Single(
        val criterion: String,
        val displayName: Component,
        val icon: ItemStackTemplate? = null,
    ) : RequirementDisplayInfo {

        override fun isDone(progress: AdvancementProgress?) = progress?.getCriterion(criterion)?.isDone == true

        companion object {
            fun fallbackFor(criterion: String) = Single(criterion, getFallbackDisplayName(criterion))
        }
    }

    data class AnyOf(
        val conditions: List<Single>,
        val names: List<String>,
    ) : RequirementDisplayInfo {
        override fun isDone(progress: AdvancementProgress?) = names.any { progress?.getCriterion(it)?.isDone == true }
    }

    companion object {
        fun parseListFrom(matrix: List<List<String>>, override: AdvancementOverride?): List<RequirementDisplayInfo> {
            val level = Minecraft.getInstance().level ?: return emptyList()
            val overrides = override?.criteria.orEmpty()
            val allCriteria = matrix.flatten().distinct().ifEmpty { return emptyList() }
            val candidates = allCriteria.mapNotNull { criterion ->
                val targetCriterion = when (val override = overrides[criterion]) {
                    is AdvancementOverride.Criterion.Manual -> return@mapNotNull null
                    is AdvancementOverride.Criterion.Remap -> override.target
                    null -> criterion
                }
                val id = parseIdentifier(targetCriterion) ?: return@mapNotNull null
                CriterionGuessDomain.entries.mapNotNull { domain ->
                    val display = domain.findDisplay(level, id) ?: return@mapNotNull null
                    CriterionGuessDomain.Candidate(criterion, domain, display)
                }
            }
            val domainScores = candidates.flatten().groupingBy { it.domain }.eachCount()
            fun List<CriterionGuessDomain.Candidate>.bestByScore() = maxByOrNull { domainScores[it.domain] ?: 0 }

            val bestByCriterion = candidates.mapNotNull { it.bestByScore() }.associateBy { it.criterion }
            val hintsByCriterion = allCriteria.associateWith { criterion ->
                when (val override = overrides[criterion]) {
                    is AdvancementOverride.Criterion.Manual -> Single(criterion, override.title, override.icon)
                    else -> bestByCriterion[criterion]?.toHint() ?: Single.fallbackFor(criterion)
                }
            }
            return matrix.mapNotNull { orGroup ->
                val first = orGroup.firstOrNull() ?: return@mapNotNull null
                if (orGroup.size == 1) {
                    return@mapNotNull hintsByCriterion[first]
                }
                val overriddenInOr = orGroup.filter { it in overrides }
                val hints = if (overriddenInOr.isNotEmpty()) {
                    overriddenInOr.mapNotNull { hintsByCriterion[it] }
                } else {
                    val bestCriterion = orGroup.mapNotNull { bestByCriterion[it] }
                        .maxByOrNull { domainScores[it.domain] ?: 0 }
                        ?.criterion ?: first
                    listOfNotNull(hintsByCriterion[bestCriterion])
                }
                AnyOf(hints, orGroup)
            }
        }
    }
}

private val Char.isValidNamespaceChar get() = this != '/' && isValidPathChar
private val Char.isValidPathChar get() = Identifier.validPathChar(this)

private fun splitNamespaceAndPath(rawId: String): Pair<String, String> {
    val parts = rawId.split(Identifier.NAMESPACE_SEPARATOR, limit = 2)
    return if (parts.size == 2) parts[0] to parts[1] else Identifier.DEFAULT_NAMESPACE to parts[0]
}

private fun parseIdentifier(criterion: String): Identifier? {
    val normalized = criterion.trim().lowercase(Locale.ROOT).replace(' ', '_').ifEmpty { return null }
    val (rawNamespace, rawPath) = splitNamespaceAndPath(normalized)
    val fixedPath = rawPath.filter { it.isValidPathChar }.ifEmpty { return null }
    val fixedNamespace = rawNamespace.filter { it.isValidNamespaceChar }.ifEmpty { return null }
    return Identifier.tryBuild(fixedNamespace, fixedPath)
}

private fun getFallbackDisplayName(criterion: String): Component {
    val (namespace, path) = splitNamespaceAndPath(criterion)
    val formattedName = path.split('_', '/', '.').filter { it.isNotEmpty() }.joinToString(" ") { it.capitalized() }
    val text = if (namespace == Identifier.DEFAULT_NAMESPACE) {
        formattedName
    } else {
        "$formattedName (${namespace.capitalized()})"
    }
    return Component.literal(text)
}
