package io.github.diskria.achievetodo.features.advancements.search

import io.github.diskria.achievetodo.ModLang

enum class AdvancementsSearchMode(val icon: List<String>, val usesVirtualTab: Boolean, val requiresQuery: Boolean) {
    GRID(
        icon = listOf(
            "###..###",
            "#.####.#",
            "###..###",
            ".#....#.",
            ".#....#.",
            "###..###",
            "#.####.#",
            "###..###",
        ),
        usesVirtualTab = true,
        requiresQuery = true,
    ),
    TREE(
        icon = listOf(
            ".....###",
            "...###.#",
            "#..#.###",
            "####....",
            "####....",
            "#..#.###",
            "...###.#",
            ".....###",
        ),
        usesVirtualTab = false,
        requiresQuery = true,
    ),
    CRITERIA(
        icon = listOf(
            ".######.",
            "#......#",
            "#.####.#",
            "#......#",
            "#......#",
            "#.####.#",
            "#......#",
            ".######.",
        ),
        usesVirtualTab = true,
        requiresQuery = false,
    );

    val displayName = context(this) { ModLang.advancementsSearchMode() }

    companion object {
        val RTL_ORDER = entries.reversed()
        val DEFAULT = TREE
    }
}
