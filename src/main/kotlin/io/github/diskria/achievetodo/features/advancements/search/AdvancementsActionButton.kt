package io.github.diskria.achievetodo.features.advancements.search

import io.github.diskria.achievetodo.ModLang

enum class AdvancementsActionButton(val icon: List<String>) {
    DICE_ROLL(
        icon = listOf(
            "########",
            "#......#",
            "#...##.#",
            "#...##.#",
            "#.##...#",
            "#.##...#",
            "#......#",
            "########",
        ),
    );

    val displayName = context(this) { ModLang.advancementsAction() }

    companion object {
        val RTL_ORDER = entries.reversed()
    }
}
