package io.github.diskria.achievetodo.features.advancements.overrides

import io.github.diskria.achievetodo.VanillaLang
import io.github.diskria.achievetodo.extensions.wrapInParentheses
import io.github.diskria.achievetodo.features.advancements.overrides.RequirementDisplayInfo.Single
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.core.BlockPos
import net.minecraft.core.component.DataComponents
import net.minecraft.core.registries.Registries
import net.minecraft.locale.Language
import net.minecraft.network.chat.CommonComponents
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.resources.ResourceKey
import net.minecraft.world.entity.EntityTypes
import net.minecraft.world.entity.npc.villager.VillagerProfession
import net.minecraft.world.item.*
import net.minecraft.world.item.alchemy.PotionContents
import net.minecraft.world.item.component.DyedItemColor
import net.minecraft.world.item.enchantment.Enchantment
import net.minecraft.world.item.enchantment.EnchantmentHelper
import net.minecraft.world.item.enchantment.EnchantmentInstance
import kotlin.jvm.optionals.getOrNull

enum class CriterionGuessDomain {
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

    class Display(val name: Component, val icon: ItemStack? = null)

    class Candidate(val criterion: String, val domain: CriterionGuessDomain, val display: Display) {
        fun toHint() = Single(criterion, display.name, display.icon?.let { ItemStackTemplate.fromStack(it) })
    }
}
