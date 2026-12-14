package io.github.diskria.achievetodo.qol

import com.llamalad7.mixinextras.injector.ModifyExpressionValue
import com.llamalad7.mixinextras.injector.ModifyReceiver
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod
import com.llamalad7.mixinextras.injector.wrapoperation.Operation
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation
import com.llamalad7.mixinextras.sugar.Local
import io.github.diskria.achievetodo.extensions.*
import io.github.diskria.achievetodo.qol.AdvancementsFogHint.Companion.ID_NAMESPACE
import io.github.diskria.achievetodo.qol.AdvancementsFogHint.Companion.ROOT_PATH_PREFIX
import io.github.diskria.achievetodo.qol.AdvancementsFogHint.Companion.TASK_PATH_PREFIX
import io.github.diskria.achievetodo.utils.parent
import io.github.diskria.achievetodo.utils.screen
import io.github.diskria.achievetodo.utils.withItemTempAlpha
import io.github.diskria.lapis.annotations.*
import net.fabricmc.api.EnvType
import net.fabricmc.api.Environment
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking
import net.minecraft.advancements.AdvancementHolder
import net.minecraft.advancements.AdvancementNode
import net.minecraft.advancements.AdvancementType
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.GuiPipeline
import net.minecraft.client.gui.render.GuiRenderer
import net.minecraft.client.gui.screens.advancements.AdvancementTab
import net.minecraft.client.gui.screens.advancements.AdvancementTabType.*
import net.minecraft.client.gui.screens.advancements.AdvancementWidget
import net.minecraft.client.gui.screens.advancements.AdvancementsScreen
import net.minecraft.network.chat.Component
import net.minecraft.network.codec.ByteBufCodecs
import net.minecraft.network.codec.StreamCodec
import net.minecraft.network.protocol.Packet
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.minecraft.resources.Identifier
import net.minecraft.server.PlayerAdvancements
import net.minecraft.server.level.ServerPlayer
import net.minecraft.server.network.ServerGamePacketListenerImpl
import net.minecraft.util.CommonColors
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.ItemStackTemplate
import org.spongepowered.asm.mixin.injection.At
import javax.lang.model.element.Modifier.FINAL
import javax.lang.model.element.Modifier.PRIVATE

object AdvancementsFogManager {

    fun init() {
        ClientboundUpdateAdvancementsFogPayload.register()
    }

    @Environment(EnvType.CLIENT)
    object Client {

        val rootHints = mutableMapOf<Identifier, AdvancementNode>()
        private val taskHints = mutableMapOf<Identifier, List<AdvancementsFogHint>>()

        fun init() {
            ClientboundUpdateAdvancementsFogPayload.Client.listen { reset, addedRootHints, addedTaskHints, removed ->
                if (reset) {
                    rootHints.clear()
                    taskHints.clear()
                }
                removed.forEach {
                    rootHints.remove(it)
                    taskHints.remove(it)
                }
                addedRootHints.forEach { (id, icon) ->
                    val holder = buildAdvancementHolder(AdvancementsFogHint.rootIdFor(id)) {
                        rootDisplay(icon = icon)
                    }
                    rootHints[id] = AdvancementNode(holder, null)
                    taskHints.remove(id)
                }
                addedTaskHints.forEach { (id, newHints) ->
                    rootHints.remove(id)
                    taskHints[id] = newHints
                }
            }
            ClientPlayConnectionEvents.DISCONNECT.register { _, _ ->
                rootHints.clear()
                taskHints.clear()
            }
        }

        fun getTaskHintsFor(advancementId: Identifier) = taskHints[advancementId]
    }
}

class ClientboundUpdateAdvancementsFogPayload private constructor(
    private val reset: Boolean,
    private val addedRootHints: Map<Identifier, ItemStackTemplate>,
    private val addedTaskHints: Map<Identifier, List<AdvancementsFogHint>>,
    private val removed: Set<Identifier>,
) : CustomPacketPayload {

    override fun type() = TYPE

    object Server {
        context(player: ServerPlayer)
        fun send(
            reset: Boolean,
            addedRootHints: Map<Identifier, ItemStackTemplate>,
            addedTaskHints: Map<Identifier, List<AdvancementsFogHint>>,
            removed: Set<Identifier>,
        ) {
            if (!ServerPlayNetworking.canSend(player, TYPE)) return
            ServerPlayNetworking.send(
                player,
                ClientboundUpdateAdvancementsFogPayload(reset, addedRootHints, addedTaskHints, removed)
            )
        }
    }

    @Environment(EnvType.CLIENT)
    object Client {
        fun listen(
            action: ClientPlayNetworking.Context.(
                reset: Boolean,
                addedRootHints: Map<Identifier, ItemStackTemplate>,
                addedTaskHints: Map<Identifier, List<AdvancementsFogHint>>,
                removed: Set<Identifier>,
            ) -> Unit
        ) {
            ClientPlayNetworking.registerGlobalReceiver(TYPE) { payload, context ->
                context.action(payload.reset, payload.addedRootHints, payload.addedTaskHints, payload.removed)
            }
        }
    }

    companion object {
        private typealias Payload = ClientboundUpdateAdvancementsFogPayload

        private val TYPE = payloadTypeOf<Payload>()
        private val CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL,
            Payload::reset,
            mapCodecOf(Identifier.STREAM_CODEC to ItemStackTemplate.STREAM_CODEC),
            Payload::addedRootHints,
            mapCodecOf(Identifier.STREAM_CODEC to listCodecOf(AdvancementsFogHint.STREAM_CODEC)),
            Payload::addedTaskHints,
            setCodecOf(Identifier.STREAM_CODEC),
            Payload::removed,
            ::Payload
        )

        fun register() = PayloadTypeRegistry.clientboundPlay().register(TYPE, CODEC)
    }
}

data class AdvancementsFogHint(val icon: ItemStackTemplate, val x: Float, val y: Float) {
    companion object {
        const val ID_NAMESPACE = "advancements_explorer-fog"
        const val TASK_PATH_PREFIX = "task/"
        const val ROOT_PATH_PREFIX = "root/"

        val STREAM_CODEC = StreamCodec.composite(
            ItemStackTemplate.STREAM_CODEC, AdvancementsFogHint::icon,
            ByteBufCodecs.FLOAT, AdvancementsFogHint::x,
            ByteBufCodecs.FLOAT, AdvancementsFogHint::y,
            ::AdvancementsFogHint
        )

        fun taskIdFor(parentRealId: Identifier, index: Int) = Identifier.fromNamespaceAndPath(
            ID_NAMESPACE, "$TASK_PATH_PREFIX${parentRealId.namespace}/${parentRealId.path}/$index"
        )

        fun rootIdFor(realTabId: Identifier) = Identifier.fromNamespaceAndPath(
            ID_NAMESPACE, "$ROOT_PATH_PREFIX${realTabId.namespace}/${realTabId.path}"
        )

        fun unwrapRealTabId(rootId: Identifier): Identifier? =
            if (rootId.isFogRootHint) Identifier.tryBySeparator(rootId.path.removePrefix(ROOT_PATH_PREFIX), '/')
            else null
    }
}

val AdvancementHolder.isFogTaskHint get() = id.namespace == ID_NAMESPACE && id.path.startsWith(TASK_PATH_PREFIX)
val AdvancementHolder.isFogRootHint get() = id.isFogRootHint
private val Identifier.isFogRootHint get() = namespace == ID_NAMESPACE && path.startsWith(ROOT_PATH_PREFIX)

@KMixin<PlayerAdvancements>(Side.Common)
abstract class FogAdvancementsTracker {

    @WrapOperation(
        method = ["flushDirty"],
        at = [At(
            value = "INVOKE",
            target = "Lnet/minecraft/server/network/ServerGamePacketListenerImpl;send(Lnet/minecraft/network/protocol/Packet;)V"
        )]
    )
    context(
        @Local(name = ["added"]) addedNodes: Set<AdvancementNode>,
        @Local(name = ["removed"]) removedNodeIds: Set<Identifier>,
    )
    fun sendFogUpdate(connection: ServerGamePacketListenerImpl, packet: Packet<*>, op: Op<Unit>) {
        val tree = connection.player.level().server.advancements.tree()
        val nodesToCheck = buildSet {
            addedNodes.forEach { node ->
                if (!node.isDisplayable) return@forEach
                add(node)
                node.parent()?.let { parent ->
                    if (parent.isRevealed) add(parent)
                }
            }
            removedNodeIds.forEach { id ->
                val node = tree[id] ?: return@forEach
                if (!node.isDisplayable) return@forEach
                node.parent()?.let { parent ->
                    if (parent.isRevealed) add(parent)
                }
            }
        }
        val removed = removedNodeIds.filterTo(mutableSetOf()) { id ->
            val node = tree[id] ?: return@filterTo true
            node.isDisplayable && node.children().any { it.isDisplayable }
        }
        val addedTaskHints = mutableMapOf<Identifier, List<AdvancementsFogHint>>()
        nodesToCheck.forEach { node ->
            val id = node.holder().id
            val hints = node.children().mapNotNull { child ->
                if (child.isRevealed) return@mapNotNull null
                val childDisplay = child.visibleDisplay ?: return@mapNotNull null
                if (childDisplay.hidden) return@mapNotNull null
                AdvancementsFogHint(childDisplay.icon, child.x(), child.y())
            }
            if (hints.isNotEmpty()) {
                addedTaskHints[id] = hints
                removed.remove(id)
            } else if (node !in addedNodes || node.isRoot) {
                removed.add(id)
            }
        }
        val addedRootHints = mutableMapOf<Identifier, ItemStackTemplate>()
        if (isFirstPacket) {
            tree.roots().forEach { root ->
                if (root.isRevealed) return@forEach
                val display = root.visibleDisplay ?: return@forEach
                if (display.hidden) return@forEach
                addedRootHints[root.holder().id] = display.icon
            }
        } else {
            removedNodeIds.forEach { id ->
                val node = tree[id] ?: return@forEach
                if (node.isTask) return@forEach
                val display = node.visibleDisplay ?: return@forEach
                if (display.hidden) return@forEach
                addedRootHints[id] = display.icon
            }
        }
        if (isFirstPacket || addedTaskHints.isNotEmpty() || addedRootHints.isNotEmpty() || removed.isNotEmpty()) {
            context(connection.player) {
                ClientboundUpdateAdvancementsFogPayload.Server.send(
                    reset = isFirstPacket,
                    addedRootHints = addedRootHints,
                    addedTaskHints = addedTaskHints,
                    removed = removed,
                )
            }
        }
        op(connection, packet)
    }

    @KShadow(PRIVATE)
    abstract val isFirstPacket: Boolean

    @MappingName("visible")
    @KShadow(PRIVATE, FINAL)
    abstract val revealed: Set<AdvancementHolder>

    private val AdvancementNode.isRevealed get() = holder() in revealed
}

@KMixin<AdvancementsScreen>(Side.Client)
abstract class FogAdvancementsScreen {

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
abstract class FogAdvancementTab(@Origin val tab: AdvancementTab) {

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
            LEFT -> graphics.drawHorizontalZebra(centerX, windowLeft - 1, centerY, windowLeft, windowTop)
            ABOVE -> graphics.drawVerticalZebra(centerX, centerY, windowTop - 1, windowLeft, windowTop)
            RIGHT -> graphics.drawHorizontalZebra(tab.screen.windowRight, centerX, centerY, windowLeft, windowTop)
            BELOW -> graphics.drawVerticalZebra(centerX, tab.screen.windowBottom, centerY, windowLeft, windowTop)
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
}

@KMixin<AdvancementWidget>(Side.Client)
abstract class FogAdvancementWidgetTaskHintChildren(@Origin val widget: AdvancementWidget) {

    @Extension
    val fogTaskHints: List<AdvancementWidget> get() = children.filter { it.advancement.isFogTaskHint }

    @Extension
    fun attachFogTaskHints(tab: AdvancementTab) {
        AdvancementsFogManager.Client.getTaskHintsFor(advancementNode.holder().id)?.forEachIndexed { index, hint ->
            val childHolder = buildAdvancementHolder(AdvancementsFogHint.taskIdFor(widget.advancementId, index)) {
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
abstract class FogAdvancementWidgetTaskHintRenderer(@Origin val widget: AdvancementWidget) {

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
        graphics.drawHorizontalZebra(x0, x1, y, scrollX, scrollY)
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
        graphics.drawVerticalZebra(x, y0, y1, scrollX, scrollY)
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

private fun GuiGraphicsExtractor.drawHorizontalZebra(x0: Int, x1: Int, y: Int, offsetX: Int, offsetY: Int) {
    (minOf(x0, x1)..maxOf(x0, x1)).forEach { x -> drawChessboardCell(x, y, offsetX, offsetY) }
}

private fun GuiGraphicsExtractor.drawVerticalZebra(x: Int, y0: Int, y1: Int, offsetX: Int, offsetY: Int) {
    (minOf(y0, y1)..maxOf(y0, y1)).forEach { y -> drawChessboardCell(x, y, offsetX, offsetY) }
}

private fun GuiGraphicsExtractor.drawChessboardCell(px: Int, py: Int, offsetX: Int, offsetY: Int) {
    val isWhiteCell = ((px - offsetX) + (py - offsetY)).isEven()
    fill(px, py, px + 1, py + 1, if (isWhiteCell) CommonColors.WHITE else CommonColors.BLACK)
}

private const val FOG_HINT_ALPHA = 0.5f
private const val HALF_ITEM_SIZE = GuiRenderer.DEFAULT_ITEM_SIZE / 2
private val NO_SPOILERS = Component.literal("???")
