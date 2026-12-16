package io.github.diskria.achievetodo.features.advancements.clicks

import io.github.diskria.achievetodo.AchieveToDoMod
import io.github.diskria.achievetodo.datagen.AbilitiesTabGenerator
import io.github.diskria.achievetodo.features.advancements.BacapAdvancements
import io.github.diskria.achievetodo.features.bacap.suite.BacCorePack
import io.github.diskria.lapis.annotations.Extension
import io.github.diskria.lapis.annotations.KMixin
import io.github.diskria.lapis.annotations.Origin
import io.github.diskria.lapis.annotations.Side
import net.minecraft.advancements.AdvancementNode
import net.minecraft.client.gui.screens.ConfirmLinkScreen
import net.minecraft.client.gui.screens.advancements.AdvancementsScreen
import java.net.URI

@KMixin<AdvancementsScreen>(Side.Client)
abstract class ClickableBacapWidgets(@Origin val screen: AdvancementsScreen) {

    @Extension
    fun resolveOpenLinkClickListener(node: AdvancementNode): AdvancementClickListener? {
        val uri = when (node.holder().id) {
            BacapAdvancements.MAIN_TAB_ID -> BACAP_ON_MODRINTH_PAGE
            AbilitiesTabGenerator.TAB_ID -> AchieveToDoMod.MODRINTH_PAGE
            else -> return null
        }
        return AdvancementClickListener {
            ConfirmLinkScreen.confirmLinkNow(screen, uri)
            return@AdvancementClickListener true
        }
    }

    companion object {
        private val BACAP_ON_MODRINTH_PAGE = URI.create(BacCorePack.MAIN.pageUrl)
    }
}
