package io.github.diskria.achievetodo.features.advancements.search

import com.llamalad7.mixinextras.injector.ModifyReturnValue
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation
import com.llamalad7.mixinextras.sugar.Local
import io.github.diskria.achievetodo.Colors
import io.github.diskria.achievetodo.extensions.*
import io.github.diskria.achievetodo.features.advancements.fixes.screen
import io.github.diskria.achievetodo.features.advancements.fixes.tab
import io.github.diskria.achievetodo.features.advancements.fog.isFogTaskHint
import io.github.diskria.achievetodo.utils.withItemTempAlpha
import io.github.diskria.lapis.annotations.*
import net.minecraft.ChatFormatting
import net.minecraft.advancements.AdvancementHolder
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.GuiPipeline
import net.minecraft.client.gui.screens.advancements.AdvancementTab
import net.minecraft.client.gui.screens.advancements.AdvancementWidget
import net.minecraft.client.gui.screens.advancements.AdvancementsScreen
import net.minecraft.client.multiplayer.ClientAdvancements
import net.minecraft.network.chat.CommonComponents
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.world.item.ItemStack
import org.spongepowered.asm.mixin.injection.At
import javax.lang.model.element.Modifier.FINAL
import javax.lang.model.element.Modifier.PRIVATE

@KMixin<AdvancementsScreen>(Side.Client)
abstract class SearchTreeModeResultsHolder(@Origin private val screen: AdvancementsScreen) {

    private val searchResults = mutableMapOf<Identifier, MutableSet<Identifier>>()
    private val pathResults = mutableMapOf<Identifier, MutableSet<Identifier>>()

    @Extension
    fun searchInTreeMode(query: String) {
        searchResults.clear()
        pathResults.clear()
        if (query.isEmpty()) return
        val trimmedQuery = query.trim()
        advancements.searchCandidates().filter { (id, _, display) ->
            id.toString() == trimmedQuery || screen.advancementTextMatches(display, query)
        }.forEach { (id, node) ->
            val tabId = node.root().holder().id
            searchResults.getOrPut(tabId) { mutableSetOf() }.add(id)
            val tabPaths = pathResults.getOrPut(tabId) { mutableSetOf() }
            node.parents.all { tabPaths.add(it.holder().id) }
        }
    }

    @Extension
    fun countTreeSearchResultsIn(tabId: Identifier): Int =
        searchResults[tabId]?.size ?: 0

    @Extension
    fun isTreeSearchResult(tabId: Identifier, advancementId: Identifier): Boolean =
        searchResults[tabId]?.contains(advancementId) == true

    @Extension
    fun leadsToTreeSearchResult(tabId: Identifier, advancementId: Identifier): Boolean =
        pathResults[tabId]?.contains(advancementId) == true

    @KShadow(PRIVATE, FINAL)
    abstract val advancements: ClientAdvancements

    @KShadow(PRIVATE, FINAL)
    abstract val tabs: Map<AdvancementHolder, AdvancementTab>
}

@KMixin<AdvancementTab>(Side.Client)
abstract class SearchTreeModeResultsTabDecorator {
    @ModifyReturnValue(method = ["getTitle"], at = [At("RETURN")])
    fun AdvancementTab.attachFoundCount(original: Component): Component {
        if (screen.activeSearchMode != AdvancementsSearchMode.TREE) return original
        val foundCountStr = screen.countTreeSearchResultsIn(id).takeIf { it > 0 } ?: "-"
        val prefix = Component.literal(foundCountStr.toString()).wrapInParentheses()
            .append(CommonComponents.SPACE)
            .withColor(Colors.GOLD).withStyle(ChatFormatting.BOLD)
        return Component.empty().append(prefix).append(original)
    }
}

@KMixin<AdvancementWidget>(Side.Client)
abstract class SearchTreeModeResultsRenderer(@Origin val widget: AdvancementWidget) {

    @Extension
    val isGoldenPath: Boolean
        get() {
            val tab = widget.tab ?: return false
            return tab.screen.leadsToTreeSearchResult(tab.id, widget.advancementId)
        }

    private val isSearchResult: Boolean
        get() = widget.screen?.activeSearchMode == AdvancementsSearchMode.TREE && !widget.isFogTaskHint

    private val isHidden: Boolean
        get() {
            if (!isSearchResult) return false
            val tab = widget.tab ?: return false
            return !tab.screen.isTreeSearchResult(tab.id, widget.advancementId)
        }

    @WrapWithCondition(
        method = ["extractRenderState"],
        at = [At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blitSprite(Lnet/minecraft/client/gui/GuiPipeline;Lnet/minecraft/resources/Identifier;IIII)V"
        )]
    )
    fun hideFrame(
        graphics: GuiGraphicsExtractor,
        pipeline: GuiPipeline,
        texture: Identifier,
        x: Int, y: Int,
        width: Int, height: Int,
    ) = !isHidden

    @WrapMethod(method = ["isMouseOver"])
    fun ignoreMouse(offsetX: Int, offsetY: Int, mouseX: Int, mouseY: Int, op: Op<Boolean>) =
        !isHidden && op(offsetX, offsetY, mouseX, mouseY)

    @WrapOperation(
        method = ["extractRenderState"],
        at = [At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;fakeItem(Lnet/minecraft/world/item/ItemStack;II)V"
        )]
    )
    fun fadeItem(graphics: GuiGraphicsExtractor, stack: ItemStack, itemX: Int, itemY: Int, op: Op<Unit>) {
        if (!isHidden) {
            return op(graphics, stack, itemX, itemY)
        }
        graphics.withItemTempAlpha(MISMATCH_ALPHA) {
            op(graphics, stack, itemX, itemY)
        }
    }

    @WrapOperation(
        method = ["extractConnectivity"],
        at = [At(value = "INVOKE", target = "Ljava/util/List;iterator()Ljava/util/Iterator;")]
    )
    fun bringGoldenPathsToFront(children: List<AdvancementWidget>, op: Op<Iterator<AdvancementWidget>>) =
        op(if (isSearchResult) children.sortedBy { it.isGoldenPath } else children)

    @WrapOperation(
        method = ["extractConnectivity"],
        at = [At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;horizontalLine(IIII)V")]
    )
    context(
        @Local(argsOnly = true, name = ["background"]) isBorderPass: Boolean,
    )
    fun drawHorizontalGoldenPath(graphics: GuiGraphicsExtractor, x0: Int, x1: Int, y: Int, color: Int, op: Op<Unit>) {
        val finalColor = if (isSearchResult && !isBorderPass && isGoldenPath) Colors.GOLD else color
        op(graphics, x0, x1, y, finalColor)
    }

    @WrapOperation(
        method = ["extractConnectivity"],
        at = [At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;verticalLine(IIII)V")]
    )
    context(
        @Local(argsOnly = true, name = ["background"]) isBorderPass: Boolean,
    )
    fun drawVerticalGoldenPath(graphics: GuiGraphicsExtractor, x: Int, y0: Int, y1: Int, color: Int, op: Op<Unit>) {
        val finalColor = if (isSearchResult && !isBorderPass && isGoldenPath) Colors.GOLD else color
        op(graphics, x, y0, y1, finalColor)
    }

    companion object {
        private const val MISMATCH_ALPHA = 0.5f
    }
}
