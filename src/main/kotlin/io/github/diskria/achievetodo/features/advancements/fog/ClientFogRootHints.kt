package io.github.diskria.achievetodo.features.advancements.fog

import com.llamalad7.mixinextras.injector.ModifyExpressionValue
import com.llamalad7.mixinextras.injector.ModifyReceiver
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod
import com.llamalad7.mixinextras.injector.wrapoperation.Operation
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation
import com.llamalad7.mixinextras.sugar.Local
import io.github.diskria.achievetodo.extensions.Op
import io.github.diskria.achievetodo.extensions.invoke
import io.github.diskria.achievetodo.features.advancements.fixes.parent
import io.github.diskria.achievetodo.features.advancements.iconOffsetX
import io.github.diskria.achievetodo.features.advancements.iconOffsetY
import io.github.diskria.achievetodo.features.advancements.resize.windowBottom
import io.github.diskria.achievetodo.features.advancements.resize.windowLeft
import io.github.diskria.achievetodo.features.advancements.resize.windowRight
import io.github.diskria.achievetodo.features.advancements.resize.windowTop
import io.github.diskria.achievetodo.features.advancements.search.activeSearchMode
import io.github.diskria.achievetodo.features.advancements.search.isGridSearchResults
import io.github.diskria.achievetodo.utils.withItemTempAlpha
import io.github.diskria.lapis.annotations.*
import net.minecraft.advancements.AdvancementHolder
import net.minecraft.advancements.AdvancementNode
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.render.GuiRenderer
import net.minecraft.client.gui.screens.advancements.AdvancementTab
import net.minecraft.client.gui.screens.advancements.AdvancementTabType.*
import net.minecraft.client.gui.screens.advancements.AdvancementWidget
import net.minecraft.client.gui.screens.advancements.AdvancementsScreen
import org.spongepowered.asm.mixin.injection.At
import javax.lang.model.element.Modifier.FINAL
import javax.lang.model.element.Modifier.PRIVATE

@KMixin<AdvancementsScreen>(Side.Client)
abstract class ClientFogRootHintsHolder {

    @Extension
    val fogTabs: MutableMap<AdvancementHolder, AdvancementTab> = mutableMapOf()

    @ModifyExpressionValue(
        method = ["onAdvancementsUpdated"],
        at = [At(
            value = "INVOKE",
            target = "Lnet/minecraft/advancements/AdvancementTree;roots()Ljava/lang/Iterable;"
        )]
    )
    fun appendFogRootHints(roots: Iterable<AdvancementNode>): Iterable<AdvancementNode> =
        roots + AdvancementsFogManager.Client.rootHints.values

    @WrapOperation(
        method = ["init", "onAdvancementsUpdated", "onAdvancementsCleared"],
        at = [At(value = "INVOKE", target = "Ljava/util/Map;clear()V")]
    )
    fun syncFogTabsClear(map: Map<*, *>, op: Operation<Unit>) {
        op(map)
        if (map === tabs) {
            fogTabs.clear()
        }
    }

    @ModifyReceiver(
        method = ["onAdvancementsUpdated"],
        at = [At(value = "INVOKE", target = "Ljava/util/Map;containsKey(Ljava/lang/Object;)Z")]
    )
    context(
        @Local(name = ["root"]) root: AdvancementNode,
    )
    fun redirectContainsKeyToFogTabs(map: Map<*, *>, o: Any?): Map<*, *> =
        if (map === tabs && root.holder().isFogRootHint) fogTabs
        else map

    @ModifyReceiver(
        method = ["onAdvancementsUpdated"],
        at = [At(
            value = "INVOKE",
            target = "Ljava/util/Map;put(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;"
        )]
    )
    context(
        @Local(name = ["root"]) root: AdvancementNode,
    )
    fun redirectPutToFogTabs(map: Map<*, *>, k: Any, v: Any): Map<*, *> =
        if (map === tabs && root.holder().isFogRootHint) fogTabs
        else map

    @WrapOperation(
        method = ["onAdvancementsUpdated"],
        at = [At(value = "INVOKE", target = "Ljava/util/Map;size()I")]
    )
    fun accountFogTabsSize(map: Map<*, *>, op: Operation<Int>): Int {
        var size = op(map)
        if (map === tabs) {
            size += fogTabs.size
        }
        return size
    }

    @WrapMethod(method = ["extractWindow"])
    fun AdvancementsScreen.extractFogTabs(graphics: GuiGraphicsExtractor, op: Op<Unit>) {
        op(graphics)
        fogTabs.values.forEach { it.extractIcon(graphics, windowLeft, windowTop) }
    }

    @KShadow(PRIVATE, FINAL)
    abstract val tabs: Map<AdvancementHolder, AdvancementTab>
}

@KMixin<AdvancementTab>(Side.Client)
abstract class ClientFogRootHintRenderer(@Origin val tab: AdvancementTab) {

    val isFogRootHint get() = tab.rootAdvancement.isFogRootHint

    @Extension
    fun removeWidget(holder: AdvancementHolder) {
        widgets.remove(holder)
    }

    @WrapMethod(method = ["addWidget"])
    fun onAddWidget(widget: AdvancementWidget, op: Op<Unit>) {
        op(widget)
        if (tab.isGridSearchResults || isFogRootHint || widget.isFogTaskHint) return
        widget.parent?.rebuildFogTaskHints(tab)
        widget.attachFogTaskHints(tab)
    }

    @WrapMethod(method = ["extractIcon"])
    fun extractFogRootHintItem(graphics: GuiGraphicsExtractor, windowLeft: Int, windowTop: Int, op: Op<Unit>) {
        if (!isFogRootHint) return op(graphics, windowLeft, windowTop)
        val itemX = windowLeft + tab.type.getX(tab.index) + tab.type.iconOffsetX
        val itemY = windowTop + tab.type.getY(tab.index) + tab.type.iconOffsetY
        val centerX = itemX + HALF_ITEM_SIZE
        val centerY = itemY + HALF_ITEM_SIZE
        when (tab.type) {
            LEFT -> graphics.drawHorizontalHintPath(centerX, windowLeft - 1, centerY, windowLeft, windowTop)
            ABOVE -> graphics.drawVerticalHintPath(centerX, centerY, windowTop - 1, windowLeft, windowTop)
            RIGHT -> graphics.drawHorizontalHintPath(tab.screen.windowRight, centerX, centerY, windowLeft, windowTop)
            BELOW -> graphics.drawVerticalHintPath(centerX, tab.screen.windowBottom, centerY, windowLeft, windowTop)
        }
        graphics.withItemTempAlpha(FOG_HINT_ALPHA) {
            op(graphics, windowLeft, windowTop)
        }
        if (tab.screen.activeSearchMode != null) return
        val mouseX = graphics.mouseX()
        val mouseY = graphics.mouseY()
        val itemSize = GuiRenderer.DEFAULT_ITEM_SIZE
        if (mouseX in itemX..<(itemX + itemSize) && mouseY in itemY..<(itemY + itemSize)) {
            graphics.setTooltipForNextFrame(minecraft.font, NO_SPOILERS, mouseX, mouseY)
        }
    }

    @KShadow(PRIVATE, FINAL)
    abstract val minecraft: Minecraft

    @KShadow(PRIVATE, FINAL)
    abstract val widgets: MutableMap<AdvancementHolder, AdvancementWidget>

    companion object {
        const val HALF_ITEM_SIZE = GuiRenderer.DEFAULT_ITEM_SIZE / 2
    }
}
