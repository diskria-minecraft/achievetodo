package io.github.diskria.achievetodo.datagen

import com.google.common.hash.Hashing
import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.JsonPrimitive
import com.mojang.serialization.Codec
import com.mojang.serialization.JsonOps
import io.github.diskria.achievetodo.AchieveToDoMod
import io.github.diskria.achievetodo.ModLang
import io.github.diskria.achievetodo.abilities.AbilityType
import io.github.diskria.achievetodo.client.gui.DesignCodePalette
import io.github.diskria.achievetodo.extensions.buildTechnicalAdvancement
import io.github.diskria.achievetodo.extensions.withFooterStyle
import io.github.diskria.achievetodo.qol.BacapLang
import io.github.diskria.achievetodo.qol.FlashAdvancementClickEvent
import net.fabricmc.fabric.api.datagen.v1.FabricPackOutput
import net.minecraft.advancements.Advancement
import net.minecraft.advancements.AdvancementRewards
import net.minecraft.advancements.AdvancementType
import net.minecraft.advancements.triggers.CriteriaTriggers
import net.minecraft.advancements.triggers.ImpossibleTrigger
import net.minecraft.advancements.triggers.PlayerTrigger
import net.minecraft.client.data.models.model.TextureMapping
import net.minecraft.commands.arguments.selector.EntitySelector
import net.minecraft.core.HolderLookup
import net.minecraft.core.registries.Registries
import net.minecraft.data.CachedOutput
import net.minecraft.data.DataProvider
import net.minecraft.data.PackOutput
import net.minecraft.network.chat.*
import net.minecraft.resources.Identifier
import net.minecraft.resources.RegistryOps
import net.minecraft.util.Util
import net.minecraft.world.item.Items
import net.minecraft.world.level.block.Blocks
import java.nio.file.Path
import java.util.*
import java.util.concurrent.CompletableFuture

class AbilitiesTabGenerator(
    output: FabricPackOutput,
    private val registryLookup: CompletableFuture<HolderLookup.Provider>,
) : DataProvider {

    private val advancementsDir = output.createRegistryElementsPathProvider(Registries.ADVANCEMENT)
    private val functionsDir = output.createPathProvider(PackOutput.Target.DATA_PACK, "function")

    override fun getName(): String = javaClass.simpleName

    override fun run(output: CachedOutput): CompletableFuture<*> =
        registryLookup.thenCompose { lookup ->
            val jsonSerializer = lookup.createSerializationContext(JsonOps.INSTANCE)
            val futures = context(output, jsonSerializer) { generateAdvancements() }
            CompletableFuture.allOf(*futures.toTypedArray())
        }

    context(output: CachedOutput, jsonSerializer: RegistryOps<JsonElement>)
    private fun generateAdvancements(): List<CompletableFuture<*>> {
        val futures = mutableListOf<CompletableFuture<*>>()
        val rootHolder = buildTechnicalAdvancement(ROOT_ID) {
            rootDisplay(
                /* icon = */ Items.BARRIER,
                /* title = */ Component.literal(AchieveToDoMod.NAME),
                /* description = */ ModLang.abilitiesTabRootDescription,
                /* background = */ TextureMapping.getBlockTexture(BACKGROUND).sprite,
                /* frame = */ AdvancementType.TASK,
                /* showToast = */ false,
                /* announceChat = */ false,
                /* hidden = */ false,
            )
            addCriterion("tick", tickCriterion)
        }
        futures += output.writeText(
            text = rootHolder.value.toCompactJson(Advancement.CODEC),
            path = advancementsDir.json(rootHolder.id),
        )

        AbilityType.entries.forEach { ability ->
            val id = idFor(ability)
            val holder = buildTechnicalAdvancement(id) {
                parent(rootHolder)
                display(
                    /* icon = */ ability.icon ?: error("Unexpected icon for ability '${ability.id}'."),
                    /* title = */ ability.title,
                    /* description = */ ability.description,
                    /* frame = */ AdvancementType.TASK,
                    /* showToast = */ true,
                    /* announceChat = */ false,
                    /* hidden = */ false,
                )
                rewards(AdvancementRewards.Builder.function(id))
                addCriterion(DEMYSTIFIED_CRITERION, impossibleCriterion)
                addCriterion(UNLOCKED_CRITERION, impossibleCriterion)
            }
            futures += output.writeText(
                text = holder.value.toCompactJson(Advancement.CODEC),
                path = advancementsDir.json(holder.id),
            )
            futures += generateRewardFunction(ability, id)
        }

        return futures
    }

    context(output: CachedOutput, jsonSerializer: RegistryOps<JsonElement>)
    private fun generateRewardFunction(ability: AbilityType, id: Identifier): CompletableFuture<*> {
        val color = DesignCodePalette.TEXT_COLOR
        val coloredTitle = ability.title.copy().withStyle(color)
        val title = coloredTitle.copy().withStyle {
            val tooltipText = Component.empty()
                .append(coloredTitle)
                .append(CommonComponents.NEW_LINE)
                .append(ability.description.copy().withStyle(color))
                .append(CommonComponents.NEW_LINE)
                .append(BacapLang.formatTab(AchieveToDoMod.NAME).withFooterStyle())
                .append(FlashAdvancementClickEvent.clickableHint)
            val showTooltip = HoverEvent.ShowText(tooltipText)
            val flashAdvancement = requireNotNull(FlashAdvancementClickEvent.create(id))
            it.withHoverEvent(showTooltip).withClickEvent(flashAdvancement)
        }
        val atSelf = EntitySelector.COMPILABLE_CODEC.parse(
            JsonOps.INSTANCE, JsonPrimitive(EntitySelectors.SELF)
        ).getOrThrow()
        val message = ModLang.abilityUnlockedChatMessage(
            Component.selector(atSelf, Optional.empty()),
            ComponentUtils.wrapInSquareBrackets(title).withStyle(color)
        )
        val command = "tellraw ${EntitySelectors.ALL} ${message.toCompactJson(ComponentSerialization.CODEC)}"
        return output.writeText(command, functionsDir.file(id, "mcfunction"))
    }

    object EntitySelectors {
        const val SELF = "@s"
        const val ALL = "@a"
    }

    companion object {
        const val ID_NAMESPACE = "${AchieveToDoMod.ID}_abilities"
        const val DEMYSTIFIED_CRITERION: String = "demystified"
        const val UNLOCKED_CRITERION: String = "unlocked"

        private val BACKGROUND = Blocks.PACKED_ICE_BRICKS
        private val ROOT_ID = Identifier.fromNamespaceAndPath(ID_NAMESPACE, "root")

        fun idFor(ability: AbilityType) = Identifier.fromNamespaceAndPath(ID_NAMESPACE, ability.id)
    }
}

private val tickCriterion = PlayerTrigger.TriggerInstance.tick()
private val impossibleCriterion = CriteriaTriggers.IMPOSSIBLE.createCriterion(ImpossibleTrigger.TriggerInstance())

private val gson = Gson()

context(jsonSerializer: RegistryOps<JsonElement>)
private fun <T : Any> T.toCompactJson(codec: Codec<T>): String =
    gson.toJson(codec.encodeStart(jsonSerializer, this).orThrow.asJsonObject)

private fun CachedOutput.writeText(text: String, path: Path): CompletableFuture<*> =
    CompletableFuture.runAsync({
        val input = text.toByteArray()
        @Suppress("DEPRECATION") val sha1HashFun = Hashing.sha1()
        writeIfNeeded(path, input, sha1HashFun.hashBytes(input))
    }, Util.backgroundExecutor().forName("saveRawString"))
