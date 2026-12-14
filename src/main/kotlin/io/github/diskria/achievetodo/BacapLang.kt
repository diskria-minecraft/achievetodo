package io.github.diskria.achievetodo

import net.minecraft.network.chat.Component.translatable

object BacapLang {
    val TAB_UNLOCKED_REGEX = """^You have unlocked the root of the (.+?) tab$""".toRegex()

    val advancementsCount = translatable("Advancements Count")
    val firstAdvancementsCount = translatable("First Advancements Count")
    val teamAdvancementsCount = translatable("Team Advancements Count")
    val totalTeamAdvancementsCount = translatable("Total Team Advancements Count")
    val teamFirstAdvancementsCount = translatable("Team First Advancements Count")
    val firstAdvancementsInTeamCount = translatable("First Advancements in Team Count")
    val advancementPoints = translatable("Advancement Points")
    val teamAdvancementPoints = translatable("Team Advancement Points")
    val clickToView = translatable("Click to view")

    fun formatTab(name: String) = translatable($$"%1$s tab", name)
}
