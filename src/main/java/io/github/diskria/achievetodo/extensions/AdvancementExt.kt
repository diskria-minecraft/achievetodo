package io.github.diskria.achievetodo.extensions

import io.github.diskria.achievetodo.AchieveToDoMod
import net.minecraft.advancements.*
import net.minecraft.client.gui.screens.advancements.AdvancementTab
import net.minecraft.client.gui.screens.advancements.AdvancementWidget
import net.minecraft.client.multiplayer.ClientAdvancements
import net.minecraft.resources.Identifier
import kotlin.jvm.optionals.getOrNull

val AdvancementNode.isDisplayable: Boolean get() = advancement().display.isPresent
val AdvancementNode.visibleDisplay: DisplayInfo? get() = advancement().display.getOrNull()
val AdvancementNode.isAbility: Boolean get() = holder().id.namespace == AchieveToDoMod.ID
val AdvancementNode.isProgressible: Boolean get() = holder().value.requirements.size() > 1

fun AdvancementNode.hasAnyDone(isDone: (AdvancementNode) -> Boolean): Boolean =
    isDone(this) || children().any { it.hasAnyDone(isDone) }

fun AdvancementNode.countAdvancements(): Int = 1 + children().sumOf { it.countAdvancements() }

val AdvancementNode.parents get() = generateSequence(this) { it.parent() }

fun buildTechnicalAdvancement(id: Identifier, block: Advancement.Builder.() -> Unit): AdvancementHolder =
    Advancement.Builder.recipeAdvancement().apply(block).build(id)

fun AdvancementTab.addWidget(node: AdvancementNode, block: AdvancementWidget.() -> Unit = {}): AdvancementWidget {
    addAdvancement(node)
    return requireNotNull(getWidget(node.holder())).apply(block)
}

fun AdvancementNode.child(holder: AdvancementHolder, block: AdvancementNode.() -> Unit = {}): AdvancementNode =
    AdvancementNode(holder, this).apply(block)

fun ClientAdvancements.getProgressFor(id: Identifier): AdvancementProgress? =
    this[id]?.let { progress()[it] }
