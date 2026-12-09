package io.github.diskria.achievetodo

import net.minecraft.network.chat.Component.translatable

object VanillaLang {
    val advancements = translatable("gui.advancements")
    val hardcoreGameMode = translatable("selectWorld.gameMode.hardcore")
    val search = translatable("gui.recipebook.search_hint")

    fun paintingDimensions(width: Any, height: Any) = translatable("painting.dimensions", width, height)
}
