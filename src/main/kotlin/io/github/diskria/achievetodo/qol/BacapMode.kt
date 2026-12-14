package io.github.diskria.achievetodo.qol

import io.github.diskria.achievetodo.BacapLang
import io.github.diskria.achievetodo.VanillaLang
import net.minecraft.ChatFormatting.*
import net.minecraft.network.chat.Component

data class BacapMode(val objectiveName: String, val tooltipText: Component, val isPoints: Boolean = false) {

    val displayName get() = if (isPoints) BacapLang.advancementPoints else VanillaLang.advancements

    companion object {
        val ALL = listOf(
            BacapMode("bac_advancements", BacapLang.advancementsCount.withStyle(GREEN)),
            BacapMode("bac_advfirst", BacapLang.firstAdvancementsCount.withStyle(YELLOW)),
            BacapMode("bac_advancements_team", BacapLang.teamAdvancementsCount.withStyle(AQUA)),
            BacapMode("bac_advfirst_team_sum", BacapLang.totalTeamAdvancementsCount.withStyle(DARK_AQUA)),
            BacapMode("bac_advfirst_sum", BacapLang.teamFirstAdvancementsCount.withStyle(BLUE)),
            BacapMode("bac_advfirst_team", BacapLang.firstAdvancementsInTeamCount.withStyle(DARK_BLUE)),
            BacapMode(
                "bac_advancements_points",
                BacapLang.advancementPoints.withStyle(DARK_GREEN),
                isPoints = true
            ),
            BacapMode(
                "bac_advancements_team_points",
                BacapLang.teamAdvancementPoints.withStyle(DARK_AQUA),
                isPoints = true
            ),
        ).associateBy { it.objectiveName }
    }
}
