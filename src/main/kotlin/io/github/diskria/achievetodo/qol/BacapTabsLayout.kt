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
        private var dynamicOffset = 0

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

private val FIXED_TAB_LAYOUT = mapOf(
    ABOVE to listOf(
        Identifier.fromNamespaceAndPath("blazeandcave", "bacap/root"),
        Identifier.fromNamespaceAndPath("blazeandcave", "mining/root"),
        Identifier.fromNamespaceAndPath("blazeandcave", "building/root"),
        Identifier.fromNamespaceAndPath("blazeandcave", "farming/root"),
        Identifier.withDefaultNamespace("husbandry/root"),
        Identifier.fromNamespaceAndPath("blazeandcave", "monsters/root"),
        Identifier.fromNamespaceAndPath("blazeandcave", "weaponry/root"),
        Identifier.fromNamespaceAndPath("blazeandcave", "biomes/root"),
    ),
    BELOW to listOf(
        Identifier.withDefaultNamespace("adventure/root"),
        Identifier.fromNamespaceAndPath("blazeandcave", "redstone/root"),
        Identifier.fromNamespaceAndPath("blazeandcave", "enchanting/root"),
        Identifier.fromNamespaceAndPath("blazeandcave", "statistics/root"),
        Identifier.withDefaultNamespace("nether/root"),
        Identifier.fromNamespaceAndPath("blazeandcave", "potion/root"),
        Identifier.withDefaultNamespace("end/root"),
        Identifier.fromNamespaceAndPath("blazeandcave", "challenges/root"),
    ),
    LEFT to listOf(
        AbilitiesTabGenerator.TAB_ID,
    ),
)

private val FIXED_TOTAL = FIXED_TAB_LAYOUT.values.sumOf { it.size }

private val AdvancementTabType.globalStartIndex: Int
    get() = AdvancementTabType.entries.takeWhile { it != this }.sumOf { it.max }
