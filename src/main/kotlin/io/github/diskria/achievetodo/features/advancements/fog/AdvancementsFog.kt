package io.github.diskria.achievetodo.features.advancements.fog

import io.github.diskria.achievetodo.extensions.buildAdvancementHolder
import io.github.diskria.achievetodo.extensions.isEven
import io.github.diskria.achievetodo.extensions.rootDisplay
import net.fabricmc.api.EnvType
import net.fabricmc.api.Environment
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents
import net.minecraft.advancements.AdvancementNode
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.util.CommonColors

object AdvancementsFogManager {

    fun init() {
        ClientboundUpdateAdvancementsFogPayload.register()
    }

    @Environment(EnvType.CLIENT)
    object Client {

        val rootHints = mutableMapOf<Identifier, AdvancementNode>()
        private val taskHints = mutableMapOf<Identifier, List<FogHint>>()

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
                    val holder = buildAdvancementHolder(FogHint.rootIdFor(id)) {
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

fun GuiGraphicsExtractor.drawHorizontalHintPath(x0: Int, x1: Int, y: Int, offsetX: Int, offsetY: Int) {
    (minOf(x0, x1)..maxOf(x0, x1)).forEach { x -> drawChessboardCell(x, y, offsetX, offsetY) }
}

fun GuiGraphicsExtractor.drawVerticalHintPath(x: Int, y0: Int, y1: Int, offsetX: Int, offsetY: Int) {
    (minOf(y0, y1)..maxOf(y0, y1)).forEach { y -> drawChessboardCell(x, y, offsetX, offsetY) }
}

fun GuiGraphicsExtractor.drawChessboardCell(px: Int, py: Int, offsetX: Int, offsetY: Int) {
    val isWhiteCell = ((px - offsetX) + (py - offsetY)).isEven()
    fill(px, py, px + 1, py + 1, if (isWhiteCell) CommonColors.WHITE else CommonColors.BLACK)
}

const val FOG_HINT_ALPHA = 0.5f
val NO_SPOILERS = Component.literal("???")
