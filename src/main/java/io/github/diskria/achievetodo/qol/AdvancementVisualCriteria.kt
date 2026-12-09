package io.github.diskria.achievetodo.qol

import com.mojang.datafixers.util.Either
import com.mojang.serialization.Codec
import com.mojang.serialization.codecs.RecordCodecBuilder
import io.github.diskria.achievetodo.VanillaLang
import io.github.diskria.achievetodo.extensions.capitalized
import io.github.diskria.achievetodo.extensions.withCodec
import io.github.diskria.achievetodo.extensions.wrapInParentheses
import io.github.diskria.achievetodo.qol.RequirementDisplayInfo.AnyOf
import io.github.diskria.achievetodo.qol.RequirementDisplayInfo.Single
import io.github.diskria.lapis.annotations.Extension
import io.github.diskria.lapis.annotations.KMixin
import io.github.diskria.lapis.annotations.Origin
import io.github.diskria.lapis.annotations.Side
import net.fabricmc.fabric.api.resource.v1.ResourceLoader
import net.minecraft.advancements.AdvancementNode
import net.minecraft.advancements.AdvancementProgress
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.core.BlockPos
import net.minecraft.core.component.DataComponents
import net.minecraft.core.registries.Registries
import net.minecraft.locale.Language
import net.minecraft.network.chat.CommonComponents
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.ComponentSerialization
import net.minecraft.resources.FileToIdConverter
import net.minecraft.resources.Identifier
import net.minecraft.resources.ResourceKey
import net.minecraft.server.packs.PackType
import net.minecraft.server.packs.resources.ResourceManager
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener
import net.minecraft.util.profiling.ProfilerFiller
import net.minecraft.world.entity.EntityTypes
import net.minecraft.world.entity.npc.villager.VillagerProfession
import net.minecraft.world.item.*
import net.minecraft.world.item.alchemy.PotionContents
import net.minecraft.world.item.component.DyedItemColor
import net.minecraft.world.item.enchantment.Enchantment
import net.minecraft.world.item.enchantment.EnchantmentHelper
import net.minecraft.world.item.enchantment.EnchantmentInstance
import java.util.*
import kotlin.jvm.optionals.getOrNull

object AdvancementOverridesManager {

    @Volatile
    private var overrides = emptyMap<Identifier, AdvancementOverride>()

    fun init() {
        AdvancementOverridesReloadListener.register()
    }

    fun updateOverrides(map: Map<Identifier, AdvancementOverride>) {
        overrides = map
        Minecraft.getInstance().player?.connection?.advancements?.tree()?.nodes()?.forEach { node ->
            node.invalidateOverrideCache()
        }
    }

    fun findOverride(advancementId: Identifier) = overrides[advancementId]
}

class AdvancementOverridesReloadListener : SimpleJsonResourceReloadListener<AdvancementOverride>(
    AdvancementOverride.CODEC,
    FileToIdConverter.json(PATH_PREFIX)
) {
    override fun apply(
        preparations: Map<Identifier, AdvancementOverride>,
        manager: ResourceManager,
        profiler: ProfilerFiller,
    ) {
        AdvancementOverridesManager.updateOverrides(preparations.toMap())
    }

    companion object {
        private const val PATH_PREFIX = "advancement_overrides"

        fun register() {
            ResourceLoader.get(PackType.CLIENT_RESOURCES).registerReloadListener(
                Identifier.fromNamespaceAndPath("advancements_explorer", PATH_PREFIX),
                AdvancementOverridesReloadListener()
            )
        }
    }
}

data class AdvancementOverride(
    val criteria: Map<String, Criterion> = emptyMap(),
) {
    sealed interface Criterion {
        data class Remap(val target: String) : Criterion
        data class Manual(val title: Component, val icon: ItemStackTemplate? = null) : Criterion {
            companion object {
                val CODEC: Codec<Manual> = RecordCodecBuilder.create { instance ->
                    instance.group(
                        Manual::title.withCodec(ComponentSerialization.CODEC),
                        Manual::icon.withCodec(ItemStackTemplate.CODEC),
                    ).apply(instance) { title, icon -> Manual(title, icon.getOrNull()) }
                }
            }
        }

        companion object {
            val CODEC: Codec<Criterion> = Codec.either(Codec.STRING, Manual.CODEC).xmap(
                { either -> either.map({ Remap(it) }) { it } },
                { override ->
                    when (override) {
                        is Remap -> Either.left(override.target)
                        is Manual -> Either.right(override)
                    }
                }
            )
        }
    }

    companion object {
        val NONE = AdvancementOverride()

        val CODEC: Codec<AdvancementOverride> = RecordCodecBuilder.create { instance ->
            instance.group(
                AdvancementOverride::criteria.withCodec(Codec.unboundedMap(Codec.STRING, Criterion.CODEC)),
            ).apply(instance, ::AdvancementOverride)
        }
    }
}

@KMixin<AdvancementNode>(Side.Client)
abstract class AdvancementOverrideHolder(@Origin val node: AdvancementNode) {

    private var overrideCache: AdvancementOverride? = null
    private var requirementDisplaysCache: List<RequirementDisplayInfo>? = null

    @Extension
    val override: AdvancementOverride?
        get() {
            val cached = overrideCache
            if (cached != null) {
                return if (cached === AdvancementOverride.NONE) null else cached
            }
            val found = AdvancementOverridesManager.findOverride(node.holder().id)
            overrideCache = found ?: AdvancementOverride.NONE
            return found
        }

    @Extension
    val requirementDisplays: List<RequirementDisplayInfo>
        get() = requirementDisplaysCache ?: buildRequirementDisplays(
            node.advancement().requirements.requirements,
            override
        ).also { requirementDisplaysCache = it }

    @Extension
    fun invalidateOverrideCache() {
        overrideCache = null
        requirementDisplaysCache = null
    }
}

private fun buildRequirementDisplays(
    matrix: List<List<String>>,
    override: AdvancementOverride?
): List<RequirementDisplayInfo> {
    val level = Minecraft.getInstance().level ?: return emptyList()
    val overrides = override?.criteria.orEmpty()
    val criteria = matrix.flatten().distinct().ifEmpty { return emptyList() }
    val candidates = criteria.mapNotNull { criterion ->
        val targetCriterion = when (val override = overrides[criterion]) {
            is AdvancementOverride.Criterion.Manual -> return@mapNotNull null
            is AdvancementOverride.Criterion.Remap -> override.target
            null -> criterion
        }
        val id = parseIdentifier(targetCriterion) ?: return@mapNotNull null
        Domain.entries.mapNotNull { domain ->
            val display = domain.findDisplay(level, id) ?: return@mapNotNull null
            Candidate(criterion, domain, display)
        }
    }
    val domainScores = candidates.flatten().groupingBy { it.domain }.eachCount()
    fun List<Candidate>.bestByScore() = maxByOrNull { domainScores[it.domain] ?: 0 }

    val bestByCriterion = candidates.mapNotNull { it.bestByScore() }.associateBy { it.criterion }
    val hintsByCriterion = criteria.associateWith { criterion ->
        when (val override = overrides[criterion]) {
            is AdvancementOverride.Criterion.Manual -> Single(criterion, override.title, override.icon)
            else -> bestByCriterion[criterion]?.toHint() ?: Single.fallbackFor(criterion)
        }
    }
    return matrix.mapNotNull { or ->
        val first = or.firstOrNull() ?: return@mapNotNull null
        if (or.size == 1) {
            return@mapNotNull hintsByCriterion[first]
        }
        val overriddenInOr = or.filter { it in overrides }
        val hints = if (overriddenInOr.isNotEmpty()) {
            overriddenInOr.mapNotNull { hintsByCriterion[it] }
        } else {
            val bestCriterion = or.mapNotNull { bestByCriterion[it] }
                .maxByOrNull { domainScores[it.domain] ?: 0 }
                ?.criterion ?: first
            listOfNotNull(hintsByCriterion[bestCriterion])
        }
        AnyOf(hints, or)
    }
}

private enum class Domain {
    PAINTING {
        override fun findDisplay(level: ClientLevel, id: Identifier): Display? {
            val key = ResourceKey.create(Registries.PAINTING_VARIANT, id)
            val holder = level.registryAccess()[key].getOrNull() ?: return null
            val stack = Items.PAINTING.defaultInstance.apply {
                set(DataComponents.PAINTING_VARIANT, holder)
            }
            val variant = holder.value()
            val displayName = Component.empty().apply {
                variant.author.getOrNull()?.let { append(it).append(" - ") }
                variant.title.getOrNull()?.let { append(it).append(CommonComponents.SPACE) }
                append(VanillaLang.paintingDimensions(variant.width, variant.height).wrapInParentheses())
            }
            return Display(displayName, stack)
        }
    },
    POTION {
        override fun findDisplay(level: ClientLevel, id: Identifier): Display? {
            val key = ResourceKey.create(Registries.POTION, id)
            val holder = level.registryAccess()[key].getOrNull() ?: return null
            val stack = PotionContents.createItemStack(Items.POTION, holder)
            return Display(stack.hoverName, stack)
        }
    },
    ENCHANTMENT {
        override fun findDisplay(level: ClientLevel, id: Identifier): Display? {
            val digits = id.path.takeLastWhile { it.isDigit() }
            val basePath = id.path.removeSuffix(digits)
            val key = ResourceKey.create(Registries.ENCHANTMENT, id.withPath(basePath))
            val holder = level.registryAccess()[key].getOrNull() ?: return null
            val enchantment = holder.value()
            val levelNumber = digits.toIntOrNull()
            val book = EnchantmentHelper.createBook(EnchantmentInstance(holder, levelNumber ?: 1))
            val name = levelNumber?.let { Enchantment.getFullname(holder, it) } ?: enchantment.description
            return Display(name, book)
        }
    },
    VILLAGER_PROFESSION {
        override fun findDisplay(level: ClientLevel, id: Identifier): Display? {
            val registries = level.registryAccess()
            val professionKey = ResourceKey.create(Registries.VILLAGER_PROFESSION, id)
            val profession = registries[professionKey].getOrNull()?.value() ?: return null
            val poiTypeKey = ResourceKey.create(Registries.POINT_OF_INTEREST_TYPE, id)
            val poiType = registries[poiTypeKey].getOrNull()?.value()
            val workstation = poiType?.matchingStates?.firstOrNull()?.block?.asItem()?.defaultInstance
            val stack = workstation ?: Items.LEATHER_CHESTPLATE.defaultInstance.let {
                when (id) {
                    VillagerProfession.NITWIT.identifier() -> DyedItemColor.applyDyes(it, listOf(DyeColor.GREEN))
                    else -> it
                }
            }
            return Display(profession.name, stack)
        }
    },
    BIOME {
        override fun findDisplay(level: ClientLevel, id: Identifier): Display? {
            val translationKey = id.toLanguageKey("biome")
            if (!Language.getInstance().has(translationKey)) return null
            return Display(Component.translatable(translationKey), null)
        }
    },
    ITEM {
        override fun findDisplay(level: ClientLevel, id: Identifier): Display? {
            val registries = level.registryAccess()
            val itemKey = ResourceKey.create(Registries.ITEM, id)
            val item = registries[itemKey].getOrNull()?.value()
            if (item != null) {
                val stack = item.defaultInstance
                val name = stack[DataComponents.JUKEBOX_PLAYABLE]?.song?.value()?.description ?: stack.hoverName
                return Display(name, stack)
            }
            val blockKey = ResourceKey.create(Registries.BLOCK, id)
            val block = registries[blockKey].getOrNull()?.value()
            if (block != null) {
                val pickedStack = runCatching {
                    block.defaultBlockState().getCloneItemStack(level, BlockPos.ZERO, false)
                }.getOrNull()?.takeUnless { it.isEmpty } ?: return null
                return Display(block.name, pickedStack)
            }
            return null
        }
    },
    MOB_EFFECT {
        override fun findDisplay(level: ClientLevel, id: Identifier): Display? {
            val key = ResourceKey.create(Registries.MOB_EFFECT, id)
            val effect = level.registryAccess()[key].getOrNull()?.value() ?: return null
            return Display(effect.displayName, null)
        }
    },
    ENTITY_TYPE {
        override fun findDisplay(level: ClientLevel, id: Identifier): Display? {
            val entityTypeKey = ResourceKey.create(Registries.ENTITY_TYPE, id)
            val registries = level.registryAccess()
            val entityType = registries[entityTypeKey].getOrNull()?.value() ?: return null
            val spawnEgg = SpawnEggItem.byId(entityType).getOrNull()?.value()
            val associatedItem = spawnEgg ?: when (entityType) {
                EntityTypes.FISHING_BOBBER -> Items.FISHING_ROD
                EntityTypes.SMALL_FIREBALL -> Items.FIRE_CHARGE
                EntityTypes.EYE_OF_ENDER -> Items.ENDER_EYE
                else -> {
                    val itemKey = ResourceKey.create(Registries.ITEM, id)
                    registries[itemKey].getOrNull()?.value()
                }
            }
            return Display(entityType.description, associatedItem?.defaultInstance)
        }
    },
    COLOR {
        override fun findDisplay(level: ClientLevel, id: Identifier): Display? {
            val dyeColor = DyeColor.byName(id.path, null) ?: return null
            val name = Component.translatable("color.minecraft." + dyeColor.getName())
            val dyeItem = Items.DYE.pick(dyeColor)
            return Display(name, dyeItem.defaultInstance)
        }
    };

    abstract fun findDisplay(level: ClientLevel, id: Identifier): Display?
}

private class Display(val name: Component, val icon: ItemStack? = null)

private class Candidate(val criterion: String, val domain: Domain, val display: Display) {
    fun toHint() = Single(criterion, display.name, display.icon?.let { ItemStackTemplate.fromStack(it) })
}

private fun splitNamespaceAndPath(rawId: String): Pair<String, String> {
    val parts = rawId.split(Identifier.NAMESPACE_SEPARATOR, limit = 2)
    return if (parts.size == 2) parts[0] to parts[1] else Identifier.DEFAULT_NAMESPACE to parts[0]
}

private val Char.isValidNamespaceChar get() = this != '/' && isValidPathChar
private val Char.isValidPathChar get() = Identifier.validPathChar(this)
private fun parseIdentifier(criterion: String): Identifier? {
    val normalized = criterion.trim().lowercase(Locale.ROOT).replace(' ', '_').ifEmpty { return null }
    val (rawNamespace, rawPath) = splitNamespaceAndPath(normalized)
    val fixedPath = rawPath.filter { it.isValidPathChar }.ifEmpty { return null }
    val fixedNamespace = rawNamespace.filter { it.isValidNamespaceChar }.ifEmpty { return null }
    return Identifier.tryBuild(fixedNamespace, fixedPath)
}

private fun getFallbackDisplayName(criterion: String): Component {
    val (namespace, path) = splitNamespaceAndPath(criterion)
    val formattedName = path.split('_', '/', '.').filter { it.isNotEmpty() }.joinToString(" ") { it.capitalized() }
    val text = if (namespace == Identifier.DEFAULT_NAMESPACE) {
        formattedName
    } else {
        "$formattedName (${namespace.capitalized()})"
    }
    return Component.literal(text)
}

sealed interface RequirementDisplayInfo {

    fun isDone(progress: AdvancementProgress?): Boolean

    data class Single(
        val criterion: String,
        val displayName: Component,
        val icon: ItemStackTemplate? = null,
    ) : RequirementDisplayInfo {

        override fun isDone(progress: AdvancementProgress?) = progress?.getCriterion(criterion)?.isDone == true

        companion object {
            fun fallbackFor(criterion: String) = Single(criterion, getFallbackDisplayName(criterion))
        }
    }

    data class AnyOf(
        val conditions: List<Single>,
        val names: List<String>,
    ) : RequirementDisplayInfo {
        override fun isDone(progress: AdvancementProgress?) = names.any { progress?.getCriterion(it)?.isDone == true }
    }
}

//private val biomeFixes = mapOf(
//    "snowy_slopes_or_grove".fix("snowy_slopes", "grove"),
//    "old_growth_taiga".fix("old_growth_pine_taiga", "old_growth_spruce_taiga"),
//    "peaks".fix("frozen_peaks", "jagged_peaks", "stony_peaks"),
//    "frozen_ocean".fix("frozen_ocean", "deep_frozen_ocean"),
//    "cold_ocean".fix("cold_ocean", "deep_cold_ocean"),
//    "ocean".fix("ocean", "deep_ocean"),
//    "lukewarm_ocean".fix("lukewarm_ocean", "deep_lukewarm_ocean"),
//    "badlands".fix("badlands", "wooded_badlands", "eroded_badlands"),
//    "savanna".fix("savanna", "savanna_plateau", "windswept_savanna"),
//    "beach".fix("beach", "snowy_beach", "stony_shore"),
//    "river".fix("river", "frozen_river"),
//    "jungle".fix("jungle", "sparse_jungle", "bamboo_jungle"),
//    "swamp".fix("swamp", "mangrove_swamp"),
//    "birch_forest".fix("birch_forest", "old_growth_birch_forest"),
//    "forest".fix("forest", "flower_forest"),
//    "plains".fix("plains", "sunflower_plains"),
//    "windswept_hills".fix("windswept_hills", "windswept_gravelly_hills", "windswept_forest"),
//    "snowy_plains".fix("snowy_plains", "ice_spikes"),
//)
//
//private val engineerFixes = mapOf(
//    "stone_pressure_plate".fix("stone_pressure_plate", "polished_blackstone_pressure_plate"),
//    "oak_chest_boat".fix(
//        "oak_chest_boat", "spruce_chest_boat",
//        "birch_chest_boat", "jungle_chest_boat",
//        "acacia_chest_boat", "dark_oak_chest_boat",
//        "mangrove_chest_boat", "cherry_chest_boat",
//        "pale_oak_chest_boat", "poplar_chest_boat",
//    ),
//    "oak_door".fix(
//        "oak_door", "spruce_door",
//        "birch_door", "jungle_door",
//        "acacia_door", "dark_oak_door",
//        "mangrove_door", "cherry_door",
//        "pale_oak_door", "bamboo_door",
//        "crimson_door", "warped_door",
//        "poplar_door", "copper_door",
//    ),
//    "oak_trapdoor".fix(
//        "oak_trapdoor", "spruce_trapdoor",
//        "birch_trapdoor", "jungle_trapdoor",
//        "acacia_trapdoor", "dark_oak_trapdoor",
//        "mangrove_trapdoor", "cherry_trapdoor",
//        "pale_oak_trapdoor", "bamboo_trapdoor",
//        "crimson_trapdoor", "warped_trapdoor",
//        "poplar_trapdoor", "copper_trapdoor",
//    ),
//    "oak_button".fix(
//        "oak_button", "spruce_button",
//        "birch_button", "jungle_button",
//        "acacia_button", "dark_oak_button",
//        "mangrove_button", "cherry_button",
//        "pale_oak_button", "poplar_button",
//    ),
//    "oak_fence_gate".fix(
//        "oak_fence_gate", "spruce_fence_gate",
//        "birch_fence_gate", "jungle_fence_gate",
//        "acacia_fence_gate", "dark_oak_fence_gate",
//        "mangrove_fence_gate", "cherry_fence_gate",
//        "pale_oak_fence_gate", "poplar_fence_gate",
//    ),
//    "oak_pressure_plate".fix(
//        "oak_pressure_plate", "spruce_pressure_plate",
//        "birch_pressure_plate", "jungle_pressure_plate",
//        "acacia_pressure_plate", "dark_oak_pressure_plate",
//        "mangrove_pressure_plate", "cherry_pressure_plate",
//        "pale_oak_pressure_plate", "poplar_pressure_plate",
//    ),
//    "shelf".fix(
//        "oak_shelf", "spruce_shelf",
//        "birch_shelf", "jungle_shelf",
//        "acacia_shelf", "dark_oak_shelf",
//        "mangrove_shelf", "cherry_shelf",
//        "pale_oak_shelf", "poplar_shelf",
//    ),
//    "redstone_ore".fix("redstone_ore", "deepslate_redstone_ore"),
//)
//
//private val grassFixes = mapOf("grass".fix("short_grass"))
//private val chainFixes = mapOf("chain".fix("iron_chain"))
//private val scuteFixes = mapOf("scute".fix("turtle_scute"))
//private val rawFishFixes = mapOf("raw_cod".fix("cod"), "raw_salmon".fix("salmon"))
//
//private val smithingTemplates = listOf(
//    "netherite_upgrade", "sentry_armor_trim", "dune_armor_trim", "coast_armor_trim",
//    "wild_armor_trim", "wayfinder_armor_trim", "raiser_armor_trim", "shaper_armor_trim",
//    "host_armor_trim", "ward_armor_trim", "silence_armor_trim", "eye_armor_trim",
//    "vex_armor_trim", "tide_armor_trim", "snout_armor_trim", "rib_armor_trim", "spire_armor_trim",
//    "bolt_armor_trim", "flow_armor_trim",
//)
//
//private val smithingTemplateFixes = smithingTemplates.associate { it.fix("${it}_smithing_template") }
//
//private val goldenPrefixFixer: (String) -> CriterionOverride? = { rawId ->
//    if (rawId.startsWith("gold_")) {
//        CriterionOverride(listOf(LookupTarget(rawId.replaceFirst("gold_", "golden_"))))
//    } else null
//}
//
//private val villagerFixer: (String) -> CriterionOverride = { rawId ->
//    val biome = rawId.substringAfterLast('_')
//    val profession = rawId.substringBeforeLast('_').replace("_", "")
//    CriterionOverride(listOf(LookupTarget(biome), LookupTarget(profession)), CompoundStyle.ARROW)
//}
//
//private val masterEnchanterFixer: (String) -> CriterionOverride = { rawId ->
//    val base = rawId.removeSuffix("_book")
//    CriterionOverride(listOf(LookupTarget(if (base == "sweeping") "sweeping_edge" else base)))
//}
//
//private val masterArmorerFixer: (String) -> CriterionOverride? = { rawId ->
//    val slot = when {
//        rawId.startsWith("helmet") -> "helmet"
//        rawId.startsWith("chestplate") -> "chestplate"
//        rawId.startsWith("leggings") -> "leggings"
//        rawId.startsWith("boots") -> "boots"
//        else -> null
//    }
//    slot?.let {
//        CriterionOverride(listOf(LookupTarget("diamond_$it"), LookupTarget("netherite_$it")), CompoundStyle.SLASH)
//    }
//}
//
//private val suspiciousStewFixer: (String) -> CriterionOverride = { rawId ->
//    val flower = when (val prefix = rawId.substringBefore("_stew")) {
//        "tulip" -> "red_tulip"
//        "blue_orchid_dandelion" -> "dandelion"
//        else -> prefix
//    }
//    CriterionOverride(listOf(LookupTarget(flower), LookupTarget("suspicious_stew")), CompoundStyle.ARROW)
//}
//
//private val criterionOverrides: Map<Identifier, (String) -> CriterionOverride?> = mapOf(
//    "blazeandcave:redstone/travelling_bard" overrides biomeFixes,
//    "minecraft:adventure/adventuring_time" overrides biomeFixes,
//    "blazeandcave:mining/bottom_to_top" overrides mapOf("sulfur".fix("sulfur", "potent_sulfur")),
//    "blazeandcave:redstone/master_engineer" overrides engineerFixes,
//    "blazeandcave:redstone/engineer" overrides engineerFixes,
//    "blazeandcave:farming/combine_harvester" overrides mapOf(
//        "tall_dry_grass".fix("short_dry_grass", "tall_dry_grass"),
//        "dripleaves".fix("big_dripleaf"),
//    ),
//    "blazeandcave:farming/whats_new_with_composting" overrides grassFixes,
//    "blazeandcave:mining/bonfire_night" overrides grassFixes,
//    "blazeandcave:challenges/all_the_items" overrides scuteFixes + smithingTemplateFixes,
//    "blazeandcave:challenges/stack_all_the_items" overrides scuteFixes + mapOf(
//        "smithing_template".fix(*smithingTemplates.map { "${it}_smithing_template" }.toTypedArray())
//    ),
//    "blazeandcave:challenges/all_the_blocks" overrides grassFixes + chainFixes,
//    "blazeandcave:challenges/stack_all_the_blocks" overrides grassFixes + chainFixes,
//    "blazeandcave:farming/a_gluttonous_diet" overrides rawFishFixes,
//    "blazeandcave:farming/meat_lovers" overrides rawFishFixes,
//    "minecraft:husbandry/balanced_diet" overrides rawFishFixes,
//    "minecraft:adventure/trim_with_all_exclusive_armor_patterns" overrides smithingTemplateFixes,
//    "blazeandcave:adventure/stacked_smither" overrides smithingTemplateFixes,
//
//    "blazeandcave:challenges/stockbroker" overrides villagerFixer,
//    "blazeandcave:challenges/global_vaccination" overrides villagerFixer,
//    "blazeandcave:enchanting/master_enchanter" overrides masterEnchanterFixer,
//    "blazeandcave:enchanting/master_armorer" overrides masterArmorerFixer,
//    "blazeandcave:farming/im_gonna_be_sick" overrides suspiciousStewFixer,
//
//    "blazeandcave:enchanting/complete_enchanter" overrides mapOf("sweeping_book".fix("sweeping_edge")),
//    "blazeandcave:challenges/ultimate_enchanter" overrides mapOf(
//        "sweeping1".fix("sweeping_edge_1"),
//        "sweeping1_book".fix("sweeping_edge_1"),
//        "sweeping2".fix("sweeping_edge_2"),
//        "sweeping2_book".fix("sweeping_edge_2"),
//        "sweeping3".fix("sweeping_edge_3"),
//        "sweeping3_book".fix("sweeping_edge_3"),
//    ),
//    "blazeandcave:adventure/you_are_the_pillager" overrides mapOf(
//        "weapon_smith".fix("weaponsmith"),
//        "tool_smith".fix("toolsmith"),
//        "unemployed".fix("none"),
//    ),
//    "blazeandcave:potion/mad_scientist" overrides mapOf(
//        "weapon_smith".fix("weaponsmith"),
//        "tool_smith".fix("toolsmith"),
//    ),
//    "blazeandcave:adventure/master_trader" overrides mapOf(
//        "weapon_smith".fix("weaponsmith"),
//        "tool_smith".fix("toolsmith"),
//    ),
//    "blazeandcave:adventure/businessman" overrides mapOf(
//        "weapon_smith".fix("weaponsmith"),
//        "tool_smith".fix("toolsmith"),
//    ),
//    "blazeandcave:adventure/chromatic_armory" overrides mapOf(
//        "amethyst".fix("amethyst_shard"),
//        "copper".fix("copper_ingot"),
//        "gold".fix("gold_ingot"),
//        "iron".fix("iron_ingot"),
//        "lapis".fix("lapis_lazuli"),
//        "netherite".fix("netherite_ingot"),
//        "resin".fix("resin_brick"),
//    ),
//    "blazeandcave:building/ah_my_old_enemy" overrides mapOf("prismarine_bricks_stairs".fix("prismarine_brick_stairs")),
//    "blazeandcave:building/slabs_for_days" overrides mapOf("prismarine_bricks_slab".fix("prismarine_brick_slab")),
//    "blazeandcave:building/fake_fortress" overrides mapOf(
//        "red_nether_brick".fix("red_nether_bricks"),
//        "cracked_nether_brick".fix("cracked_nether_bricks"),
//    ),
//    "blazeandcave:building/greek_art_decor" overrides mapOf("quartz_chiseled".fix("chiseled_quartz_block")),
//    "blazeandcave:redstone/monstrous_music" overrides mapOf(
//        "zombie".fix("zombie_head"),
//        "creeper".fix("creeper_head"),
//        "piglin".fix("piglin_head"),
//        "dragon".fix("dragon_head"),
//        "skeleton".fix("skeleton_skull"),
//        "wither_skeleton".fix("wither_skeleton_skull"),
//    ),
//    "blazeandcave:building/fake_stronghold" overrides mapOf(
//        "normal".fix("stone_bricks"),
//        "normal_slab".fix("stone_brick_slab"),
//        "normal_stairs".fix("stone_brick_stairs"),
//        "normal_wall".fix("stone_brick_wall"),
//        "mossy".fix("mossy_stone_bricks"),
//        "mossy_slab".fix("mossy_stone_brick_slab"),
//        "mossy_stairs".fix("mossy_stone_brick_stairs"),
//        "mossy_wall".fix("mossy_stone_brick_wall"),
//        "cracked".fix("cracked_stone_bricks"),
//        "chiseled".fix("chiseled_stone_bricks"),
//    ),
//    "blazeandcave:adventure/undying_fandom" overrides { id ->
//        if (id.startsWith("tipped_arrow_")) {
//            val potionId = id.removePrefix("tipped_arrow_")
//            CriterionOverride(listOf(LookupTarget("arrow"), LookupTarget(potionId)), CompoundStyle.PLUS)
//        } else null
//    },
//    "blazeandcave:mining/weve_broken_our_last_shovel" overrides goldenPrefixFixer,
//    "blazeandcave:mining/moar_broken_tools" overrides goldenPrefixFixer,
//)
// minecraft:husbandry/complete_catalogue
// blazeandcave:adventure/raidin_master
// blazeandcave:biomes/pandamonium
// blazeandcave:biomes/birdkeeper
// blazeandcave:building/armor_display
// blazeandcave:redstone/take_notes
// blazeandcave:redstone/noteworthy
// blazeandcave:weaponry/the_aquatic_hunter
// blazeandcave:weaponry/poseidon_vs_hades
// blazeandcave:weaponry/multiclassed
// blazeandcave:weaponry/britney_spears
// blazeandcave:weaponry/pyrotechnic
// minecraft:husbandry/leash_all_frog_variants
// blazeandcave:animal/bunny_lover
// minecraft:husbandry/whole_pack
// blazeandcave:animal/paw_patrol
// blazeandcave:animal/shoe_shed
// blazeandcave:animal/axolotl_of_them
// blazeandcave:animal/tropical_collection
// blazeandcave:animal/caprymphony
// blazeandcave:animal/master_farrier
// blazeandcave:animal/colorful_cavalry
// blazeandcave:animal/llama_llama_duck_king
// blazeandcave:potion/failed_concoctions
// blazeandcave:potion/furious_ammunition
// blazeandcave:potion/gas_bomb
// blazeandcave:potion/a_much_more_doable_challenge
// blazeandcave:monsters/plane_walker
// blazeandcave:nether/this_ones_mine
// blazeandcave:nether/hung_drawn_and_bartered
// blazeandcave:nether/the_struggle_nether_ends
// blazeandcave:mining/lodes_of_applications
//
//
// blazeandcave:mining/such_a_poser
// blazeandcave:mining/all_the_balls
