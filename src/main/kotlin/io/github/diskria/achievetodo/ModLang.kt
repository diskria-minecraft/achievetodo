package io.github.diskria.achievetodo

import io.github.diskria.achievetodo.features.advancements.search.AdvancementsActionButton
import io.github.diskria.achievetodo.features.advancements.search.AdvancementsSearchMode
import io.github.diskria.achievetodo.features.bacap.suite.SuiteComponent
import net.minecraft.network.chat.Component.translatable

object ModLang {
    val suiteMissingComponentsTitle = translatable("achievetodo.suite.missing")
    val installedSuiteComponentsTitle = translatable("achievetodo.suite.installed")
    val abilitiesTabRootDescription = translatable("achievetodo.description")

    fun advancementsNotFound(searchQuery: Any) = translatable("advancements_explorer.nothing_found", searchQuery)

    fun formatSuitePackDescription(supports: Any) = translatable("achievetodo.suite.description", supports)

    context(component: SuiteComponent)
    fun suiteComponentDescription() = translatable("achievetodo.suite.${component.id}.description")

    context(mode: AdvancementsSearchMode)
    fun advancementsSearchMode() = translatable("advancements_explorer.search.mode.${mode.name.lowercase()}")

    context(button: AdvancementsActionButton)
    fun advancementsAction() = translatable("advancements_explorer.action.${button.name.lowercase()}")

    fun abilityUnlockedChatMessage(player: Any, ability: Any) =
        translatable("achievetodo.ability_unlocked_chat_message", player, ability)
}
