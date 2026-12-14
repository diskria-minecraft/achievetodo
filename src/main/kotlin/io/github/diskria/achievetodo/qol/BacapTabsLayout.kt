package io.github.diskria.achievetodo.qol

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod
import io.github.diskria.achievetodo.datagen.AbilitiesTabGenerator
import io.github.diskria.achievetodo.extensions.Op
import io.github.diskria.achievetodo.extensions.invoke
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
        val MAIN_TAB_ID = bacapId("bacap")

        private val FIXED_TAB_LAYOUT = mapOf(
            ABOVE to listOf(
                MAIN_TAB_ID,
                bacapId("mining"),
                bacapId("building"),
                bacapId("farming"),
                vanillaId("husbandry"),
                bacapId("monsters"),
                bacapId("weaponry"),
                bacapId("biomes"),
            ),
            BELOW to listOf(
                vanillaId("adventure"),
                bacapId("redstone"),
                bacapId("enchanting"),
                bacapId("statistics"),
                vanillaId("nether"),
                bacapId("potion"),
                vanillaId("end"),
                bacapId("challenges"),
            ),
            LEFT to listOf(
                AbilitiesTabGenerator.TAB_ID,
            ),
        )

        private var dynamicOffset = 0

        private fun vanillaId(pathPrefix: String, pathSuffix: String = "/root") =
            Identifier.withDefaultNamespace(pathPrefix + pathSuffix)

        private fun bacapId(pathPrefix: String, pathSuffix: String = "/root") =
            Identifier.fromNamespaceAndPath("blazeandcave", pathPrefix + pathSuffix)

        private val FIXED_TOTAL = FIXED_TAB_LAYOUT.values.sumOf { it.size }

        private val AdvancementTabType.globalStartIndex: Int
            get() = AdvancementTabType.entries.takeWhile { it != this }.sumOf { it.max }

        @WrapMethod(method = ["create"])
        fun applyFixedLayout(
            minecraft: Minecraft,
            screen: AdvancementsScreen,
            index: Int,
            root: AdvancementNode,
            op: Op<AdvancementTab?>
        ): AdvancementTab? {
            var tabId = root.holder().id
            if (tabId == AdvancementsSearchGridModeTab.TAB_ID) {
                return op(minecraft, screen, index, root)
            }
            tabId = AdvancementsFogHint.unwrapRealTabId(tabId) ?: tabId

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
