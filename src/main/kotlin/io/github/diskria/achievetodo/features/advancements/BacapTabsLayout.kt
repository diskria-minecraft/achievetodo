package io.github.diskria.achievetodo.features.advancements

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod
import io.github.diskria.achievetodo.datagen.AbilitiesTabGenerator
import io.github.diskria.achievetodo.extensions.Op
import io.github.diskria.achievetodo.extensions.invoke
import io.github.diskria.achievetodo.features.advancements.fog.FogHint
import io.github.diskria.achievetodo.features.advancements.search.isGridSearchResults
import io.github.diskria.lapis.annotations.KMixin
import io.github.diskria.lapis.annotations.Side
import net.minecraft.advancements.AdvancementNode
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.advancements.AdvancementTab
import net.minecraft.client.gui.screens.advancements.AdvancementTabType
import net.minecraft.client.gui.screens.advancements.AdvancementTabType.*
import net.minecraft.client.gui.screens.advancements.AdvancementsScreen
import net.minecraft.resources.Identifier

@KMixin<AdvancementTab>(Side.Client)
abstract class BacapTabsLayout {
    companion object {
        private val FIXED_TAB_LAYOUT = mapOf(
            ABOVE to listOf(
                BacapAdvancements.MAIN_TAB_ID,
                bacapTabId("mining"),
                bacapTabId("building"),
                bacapTabId("farming"),
                vanillaTabId("husbandry"),
                bacapTabId("monsters"),
                bacapTabId("weaponry"),
                bacapTabId("biomes"),
            ),
            BELOW to listOf(
                vanillaTabId("adventure"),
                bacapTabId("redstone"),
                bacapTabId("enchanting"),
                bacapTabId("statistics"),
                vanillaTabId("nether"),
                bacapTabId("potion"),
                vanillaTabId("end"),
                bacapTabId("challenges"),
            ),
            LEFT to listOf(
                AbilitiesTabGenerator.TAB_ID,
            ),
        )

        private var dynamicOffset = 0

        private val FIXED_TOTAL = FIXED_TAB_LAYOUT.values.sumOf { it.size }

        private val AdvancementTabType.globalStartIndex: Int
            get() = entries.takeWhile { it != this }.sumOf { it.max }

        @WrapMethod(method = ["create"])
        fun applyFixedLayout(
            minecraft: Minecraft,
            screen: AdvancementsScreen,
            index: Int,
            root: AdvancementNode,
            op: Op<AdvancementTab?>
        ): AdvancementTab? {
            var tabId = root.holder().id
            if (tabId.isGridSearchResults) {
                return op(minecraft, screen, index, root)
            }
            tabId = FogHint.unwrapTabId(tabId) ?: tabId

            if (index == 0) {
                dynamicOffset = 0
            }
            FIXED_TAB_LAYOUT.forEach { (side, ids) ->
                val sideIndex = ids.indexOf(tabId).takeIf { it in 0..<side.max }
                if (sideIndex != null) {
                    return op(minecraft, screen, side.globalStartIndex + sideIndex, root)
                }
            }
            val tab = op(minecraft, screen, FIXED_TOTAL + dynamicOffset, root)
            if (tab != null) {
                dynamicOffset++
            }
            return tab
        }
    }
}

object BacapAdvancements {
    val MAIN_TAB_ID = bacapTabId("bacap")
    val STATISTICS_TAB_ANTICHEAT = bacapAdvancementId("technical/you_are_a_big_cheater")
}

private fun vanillaTabId(pathPrefix: String, pathSuffix: String = "/root") =
    Identifier.withDefaultNamespace(pathPrefix + pathSuffix)

private fun bacapTabId(pathPrefix: String, pathSuffix: String = "/root") =
    bacapAdvancementId(pathPrefix + pathSuffix)

private fun bacapAdvancementId(path: String) = Identifier.fromNamespaceAndPath("blazeandcave", path)
