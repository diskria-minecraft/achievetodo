package io.github.diskria.achievetodo.features.landmarks

import net.minecraft.data.worldgen.features.CaveFeatures
import net.minecraft.data.worldgen.features.MiscOverworldFeatures
import net.minecraft.network.codec.ByteBufCodecs
import net.minecraft.resources.ResourceKey
import net.minecraft.util.ByIdMap
import net.minecraft.util.StringRepresentable
import net.minecraft.world.level.levelgen.feature.Feature
import net.minecraft.world.level.levelgen.structure.BuiltinStructures
import net.minecraft.world.level.levelgen.structure.BuiltinStructures.*
import net.minecraft.world.level.levelgen.structure.Structure

enum class LandmarkType(
    vararg val structureKeys: ResourceKey<Structure>,
    val featureKey: ResourceKey<Feature>? = null,
) : StringRepresentable {

    DESERT_PYRAMID(BuiltinStructures.DESERT_PYRAMID),
    JUNGLE_TEMPLE(BuiltinStructures.JUNGLE_TEMPLE),
    PILLAGER_OUTPOST(BuiltinStructures.PILLAGER_OUTPOST),
    IGLOO(BuiltinStructures.IGLOO),
    SWAMP_HUT(BuiltinStructures.SWAMP_HUT),
    WOODLAND_MANSION(BuiltinStructures.WOODLAND_MANSION),
    VILLAGES(
        VILLAGE_PLAINS,
        VILLAGE_DESERT,
        VILLAGE_SAVANNA,
        VILLAGE_SNOWY,
        VILLAGE_TAIGA,
    ),
    RUINED_PORTALS(
        RUINED_PORTAL_STANDARD,
        RUINED_PORTAL_DESERT,
        RUINED_PORTAL_JUNGLE,
        RUINED_PORTAL_SWAMP,
        RUINED_PORTAL_MOUNTAIN,
        RUINED_PORTAL_OCEAN,
        RUINED_PORTAL_NETHER,
    ),
    ABANDONED_CAMPS(
        ABANDONED_CAMP_BAMBOO_JUNGLE,
        ABANDONED_CAMP_BIRCH_FOREST,
        ABANDONED_CAMP_CHERRY_GROVE,
        ABANDONED_CAMP_DAPPLED_FOREST,
        ABANDONED_CAMP_FLOWER_FOREST,
        ABANDONED_CAMP_FOREST,
        ABANDONED_CAMP_MEADOW,
        ABANDONED_CAMP_OLD_GROWTH_BIRCH_FOREST,
        ABANDONED_CAMP_OLD_GROWTH_PINE_TAIGA,
        ABANDONED_CAMP_OLD_GROWTH_SPRUCE_TAIGA,
        ABANDONED_CAMP_PALE_GARDEN,
        ABANDONED_CAMP_SAVANNA,
        ABANDONED_CAMP_SNOWY_TAIGA,
        ABANDONED_CAMP_SPARSE_JUNGLE,
        ABANDONED_CAMP_SWAMP,
        ABANDONED_CAMP_TAIGA,
        ABANDONED_CAMP_WINDSWEPT_FOREST,
        ABANDONED_CAMP_WOODED_BADLANDS,
    ),
    BURIED_TREASURE(BuiltinStructures.BURIED_TREASURE),
    SHIPWRECKS(
        SHIPWRECK,
        SHIPWRECK_BEACHED,
    ),
    OCEAN_RUINS(
        OCEAN_RUIN_COLD,
        OCEAN_RUIN_WARM,
    ),
    OCEAN_MONUMENT(BuiltinStructures.OCEAN_MONUMENT),
    MINESHAFTS(
        MINESHAFT,
        MINESHAFT_MESA,
    ),
    TRAIL_RUINS(BuiltinStructures.TRAIL_RUINS),
    ANCIENT_CITY(BuiltinStructures.ANCIENT_CITY),
    TRIAL_CHAMBERS(BuiltinStructures.TRIAL_CHAMBERS),
    STRONGHOLD(BuiltinStructures.STRONGHOLD),
    FORTRESS(BuiltinStructures.FORTRESS),
    BASTION_REMNANT(BuiltinStructures.BASTION_REMNANT),
    END_CITY(BuiltinStructures.END_CITY),

    MONSTER_ROOM(featureKey = CaveFeatures.MONSTER_ROOM),
    DESERT_WELL(featureKey = MiscOverworldFeatures.DESERT_WELL);

    val id = name.lowercase()
    val isFeature = featureKey != null
    val isStructure = !isFeature

    override fun getSerializedName(): String = id

    companion object {
        private val BY_STRUCTURE_KEY = entries.flatMap { it.structureKeys.map { key -> key to it } }.toMap()
        private val BY_FEATURE_KEY = entries.filter { it.isFeature }.associateBy { it.featureKey }

        fun fromId(id: String) = entries.find { it.id == id }
        fun fromFeature(key: ResourceKey<Feature>) = BY_FEATURE_KEY[key]
        fun fromStructure(key: ResourceKey<Structure>) = BY_STRUCTURE_KEY[key]

        private val BY_ORDINAL = ByIdMap.continuous(
            LandmarkType::ordinal,
            entries.toTypedArray(),
            ByIdMap.OutOfBoundsStrategy.ZERO
        )

        val STREAM_CODEC = ByteBufCodecs.idMapper(BY_ORDINAL, LandmarkType::ordinal)
        val CODEC = StringRepresentable.fromEnum { entries.toTypedArray() }
    }
}
