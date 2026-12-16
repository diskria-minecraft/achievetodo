package io.github.diskria.achievetodo.features.advancements.fog

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation
import com.llamalad7.mixinextras.sugar.Local
import io.github.diskria.achievetodo.extensions.*
import io.github.diskria.achievetodo.features.advancements.fixes.screen
import io.github.diskria.achievetodo.features.advancements.flashing.flashingWidget
import io.github.diskria.achievetodo.features.advancements.resize.treeBottom
import io.github.diskria.achievetodo.features.advancements.resize.treeLeft
import io.github.diskria.achievetodo.features.advancements.resize.treeRight
import io.github.diskria.achievetodo.features.advancements.resize.treeTop
import io.github.diskria.achievetodo.features.advancements.search.activeSearchMode
import io.github.diskria.achievetodo.utils.withItemTempAlpha
import io.github.diskria.lapis.annotations.*
import net.minecraft.advancements.AdvancementNode
import net.minecraft.advancements.AdvancementType
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.GuiPipeline
import net.minecraft.client.gui.render.GuiRenderer
import net.minecraft.client.gui.screens.advancements.AdvancementTab
import net.minecraft.client.gui.screens.advancements.AdvancementWidget
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.world.item.ItemStack
import org.spongepowered.asm.mixin.injection.At
import javax.lang.model.element.Modifier.FINAL
import javax.lang.model.element.Modifier.PRIVATE

@KMixin<AdvancementWidget>(Side.Client)
abstract class ClientFogTaskHintsHolder(@Origin val widget: AdvancementWidget) {

    @Extension
    val fogTaskHints: List<AdvancementWidget> get() = children.filter { it.advancement.isFogTaskHint }

    @Extension
    fun attachFogTaskHints(tab: AdvancementTab) {
        AdvancementsFogManager.Client.getTaskHintsFor(advancementNode.holder().id)?.forEachIndexed { index, hint ->
            val childHolder = buildAdvancementHolder(FogHint.taskIdFor(widget.advancementId, index)) {
                parent(widget.advancement)
                display(hint.icon, Component.empty(), Component.empty(), AdvancementType.TASK, false, false, false)
            }
            tab.addAdvancement(advancementNode.child(childHolder) { setLocation(hint.x, hint.y) })
        }
        children.sortByDescending { it.advancement.isFogTaskHint }
    }

    @Extension
    fun rebuildFogTaskHints(tab: AdvancementTab) {
        val expectedSize = AdvancementsFogManager.Client.getTaskHintsFor(advancementNode.holder().id)?.size ?: 0
        val hints = fogTaskHints
        if (hints.size == expectedSize) return
        hints.forEach { tab.removeWidget(it.advancement) }
        children.removeAll(hints)
        attachFogTaskHints(tab)
    }

    @KShadow(PRIVATE, FINAL)
    abstract val advancementNode: AdvancementNode

    @KShadow(PRIVATE, FINAL)
    abstract val children: MutableList<AdvancementWidget>
}

@KMixin<AdvancementWidget>(Side.Client)
abstract class ClientFogTaskHintRenderer(@Origin val widget: AdvancementWidget) {

    @Extension
    val isFogTaskHint: Boolean get() = widget.advancement.isFogTaskHint

    @WrapOperation(
        method = ["extractConnectivity"],
        at = [At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;horizontalLine(IIII)V")]
    )
    context(
        @Local(argsOnly = true, name = ["xo"]) scrollX: Int,
        @Local(argsOnly = true, name = ["yo"]) scrollY: Int,
        @Local(argsOnly = true, name = ["background"]) isBorderPass: Boolean,
    )
    fun drawHorizontalZebra(graphics: GuiGraphicsExtractor, x0: Int, x1: Int, y: Int, color: Int, op: Op<Unit>) {
        if (!isFogTaskHint) return op(graphics, x0, x1, y, color)
        if (isBorderPass) return
        graphics.drawHorizontalHintPath(x0, x1, y, scrollX, scrollY)
    }

    @WrapOperation(
        method = ["extractConnectivity"],
        at = [At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;verticalLine(IIII)V")]
    )
    context(
        @Local(argsOnly = true, name = ["xo"]) scrollX: Int,
        @Local(argsOnly = true, name = ["yo"]) scrollY: Int,
        @Local(argsOnly = true, name = ["background"]) isBorderPass: Boolean,
    )
    fun drawVerticalZebra(graphics: GuiGraphicsExtractor, x: Int, y0: Int, y1: Int, color: Int, op: Op<Unit>) {
        if (!isFogTaskHint) return op(graphics, x, y0, y1, color)
        if (isBorderPass) return
        graphics.drawVerticalHintPath(x, y0, y1, scrollX, scrollY)
    }

    @WrapWithCondition(
        method = ["extractRenderState"],
        at = [At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blitSprite(Lnet/minecraft/client/gui/GuiPipeline;Lnet/minecraft/resources/Identifier;IIII)V"
        )]
    )
    fun hideFogTaskHintFrame(
        graphics: GuiGraphicsExtractor,
        pipeline: GuiPipeline,
        texture: Identifier,
        x: Int, y: Int,
        width: Int, height: Int,
    ) = !isFogTaskHint

    @WrapOperation(
        method = ["extractRenderState"],
        at = [At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;fakeItem(Lnet/minecraft/world/item/ItemStack;II)V"
        )]
    )
    fun fadeFogTaskHintItem(graphics: GuiGraphicsExtractor, stack: ItemStack, itemX: Int, itemY: Int, op: Op<Unit>) {
        if (!isFogTaskHint) return op(graphics, stack, itemX, itemY)
        graphics.withItemTempAlpha(FOG_HINT_ALPHA) {
            op(graphics, stack, itemX, itemY)
        }
        val screen = widget.screen ?: return
        if (screen.activeSearchMode != null || screen.flashingWidget != null) return
        val mouseX = graphics.mouseX()
        val mouseY = graphics.mouseY()
        val isInsideTree = mouseX in screen.treeLeft..<screen.treeRight && mouseY in screen.treeTop..<screen.treeBottom
        if (!isInsideTree) return
        val treeX = mouseX - screen.treeLeft
        val treeY = mouseY - screen.treeTop
        val itemSize = GuiRenderer.DEFAULT_ITEM_SIZE
        val isOverItem = treeX in itemX..<(itemX + itemSize) && treeY in itemY..<(itemY + itemSize)
        if (!isOverItem) return
        graphics.setTooltipForNextFrame(minecraft.font, NO_SPOILERS, mouseX, mouseY)
    }

    @WrapMethod(method = ["isMouseOver"])
    fun disableFogHintHover(offsetX: Int, offsetY: Int, mouseX: Int, mouseY: Int, op: Op<Boolean>) =
        !isFogTaskHint && op(offsetX, offsetY, mouseX, mouseY)

    @KShadow(PRIVATE, FINAL)
    abstract val minecraft: Minecraft
}
