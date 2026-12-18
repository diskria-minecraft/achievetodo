package io.github.diskria.achievetodo.extensions

import io.github.diskria.achievetodo.datagen.AbilitiesTabGenerator
import net.minecraft.advancements.*
import net.minecraft.client.data.models.model.TextureMapping
import net.minecraft.client.gui.screens.advancements.AdvancementTab
import net.minecraft.client.gui.screens.advancements.AdvancementWidget
import net.minecraft.client.multiplayer.ClientAdvancements
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.world.item.ItemStackTemplate
import net.minecraft.world.item.Items
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import kotlin.jvm.optionals.getOrNull

val AdvancementHolder.isDisplayable get() = value.display.isPresent
val AdvancementNode.isDisplayable get() = holder().isDisplayable
val AdvancementNode.visibleDisplay get() = advancement().display.getOrNull()
val AdvancementNode.isAbility get() = holder().id.namespace == AbilitiesTabGenerator.ID_NAMESPACE
val AdvancementNode.isProgressible get() = advancement().requirements.size() > 1

fun AdvancementNode.hasAnyDone(isDone: (AdvancementNode) -> Boolean): Boolean =
    isDone(this) || children().any { it.hasAnyDone(isDone) }

fun AdvancementNode.countAdvancements(): Int = 1 + children().sumOf { it.countAdvancements() }

val AdvancementNode.parents get() = generateSequence(this) { it.parent() }

fun buildAdvancementHolder(id: Identifier, block: Advancement.Builder.() -> Unit): AdvancementHolder =
    Advancement.Builder.recipeAdvancement().apply(block).build(id)

fun Advancement.Builder.rootDisplay(
    name: Component = Component.empty(),
    description: Component = Component.empty(),
    icon: ItemStackTemplate = Items.STONE.template,
    background: Block = Blocks.STONE,
    hidden: Boolean = false,
) {
    rootDisplay(
        icon,
        name,
        description,
        TextureMapping.getBlockTexture(background).sprite,
        AdvancementType.TASK,
        false,
        false,
        hidden,
    )
}

fun AdvancementTab.addWidget(node: AdvancementNode, block: AdvancementWidget.() -> Unit = {}): AdvancementWidget {
    addAdvancement(node)
    return requireNotNull(getWidget(node.holder())).apply(block)
}

fun AdvancementNode.child(holder: AdvancementHolder, block: AdvancementNode.() -> Unit = {}): AdvancementNode =
    AdvancementNode(holder, this).apply(block)

fun ClientAdvancements.getNode(advancementId: Identifier): AdvancementNode? = tree()[advancementId]
fun ClientAdvancements.getProgressFor(id: Identifier): AdvancementProgress? = this[id]?.let { progress()[it] }

val AdvancementTab.id get() = rootAdvancement.id
val AdvancementWidget.advancementId get() = advancement.id
