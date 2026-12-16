package io.github.diskria.achievetodo.features.bacap

import com.llamalad7.mixinextras.injector.ModifyExpressionValue
import com.llamalad7.mixinextras.injector.ModifyReturnValue
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod
import com.llamalad7.mixinextras.sugar.Local
import io.github.diskria.achievetodo.VanillaLang
import io.github.diskria.achievetodo.extensions.Op
import io.github.diskria.achievetodo.extensions.getProgressFor
import io.github.diskria.achievetodo.extensions.invoke
import io.github.diskria.achievetodo.toBrandGradientComponent
import io.github.diskria.lapis.annotations.Extension
import io.github.diskria.lapis.annotations.KMixin
import io.github.diskria.lapis.annotations.KShadow
import io.github.diskria.lapis.annotations.Side
import net.minecraft.advancements.AdvancementProgress
import net.minecraft.advancements.AdvancementRequirements
import net.minecraft.advancements.CriterionProgress
import net.minecraft.client.gui.screens.DeathScreen
import net.minecraft.client.player.LocalPlayer
import net.minecraft.network.chat.CommonComponents
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import net.minecraft.network.chat.MutableComponent
import net.minecraft.network.chat.numbers.NumberFormat
import net.minecraft.resources.Identifier
import net.minecraft.world.entity.Entity
import net.minecraft.world.scores.Objective
import net.minecraft.world.scores.PlayerScoreEntry
import net.minecraft.world.scores.ReadOnlyScoreInfo
import org.spongepowered.asm.mixin.injection.At
import javax.lang.model.element.Modifier.FINAL
import javax.lang.model.element.Modifier.PRIVATE

object BacapScoreFormat : NumberFormat {

    override fun format(number: Int): MutableComponent {
        val text = number.toString()
        return text.toBrandGradientComponent { index ->
            val rightOffset = text.lastIndex - index
            (1f - rightOffset / 3f).coerceIn(0f, 1f)
        }
    }

    override fun type() = throw UnsupportedOperationException("Client-side only number format")
}

@KMixin<Objective>(Side.Client)
abstract class BacapScoreboardObjectiveCustomizer {

    @ModifyReturnValue(method = ["getDisplayName"], at = [At("RETURN")])
    fun Objective.customizeDisplayName(original: Component): Component {
        val mode = BacapScoreboardMode.ALL[name] ?: return original
        return mode.displayName.withStyle {
            val showTooltip = HoverEvent.ShowText(mode.tooltipText)
            original.style.withHoverEvent(showTooltip)
        }
    }

    @ModifyReturnValue(method = ["numberFormatOrDefault"], at = [At("RETURN")])
    fun Objective.customizeNumberFormat(original: NumberFormat) =
        if (name in BacapScoreboardMode.ALL) BacapScoreFormat else original
}

@KMixin<Entity>(Side.Client)
abstract class BacapScoreboardEntityBelowNameCustomizer {
    @ModifyReturnValue(method = ["belowNameDisplay"], at = [At(value = "RETURN", ordinal = 0)])
    context(
        @Local(name = ["objective"]) objective: Objective,
        @Local(name = ["formattedValue"]) formattedValue: Component,
    )
    fun customizeBelowName(original: Component?): Component? =
        if (objective.name in BacapScoreboardMode.ALL) {
            CommonComponents.optionNameValue(objective.displayName, formattedValue)
        } else original
}

@KMixin<ReadOnlyScoreInfo>(Side.Client)
interface BacapPlayerNameScoreFormatRespecter {
    @WrapMethod(method = ["formatValue"])
    fun ReadOnlyScoreInfo.respectBacapScoreFormat(defaultFormat: NumberFormat, op: Op<MutableComponent>) =
        if (defaultFormat === BacapScoreFormat) defaultFormat.format(value()) else op(defaultFormat)
}

@KMixin<PlayerScoreEntry>(Side.Client)
abstract class BacapSidebarScoreFormatRespecter {
    @WrapMethod(method = ["formatValue"])
    fun PlayerScoreEntry.respectBacapScoreFormat(defaultFormat: NumberFormat, op: Op<MutableComponent>) =
        if (defaultFormat === BacapScoreFormat) BacapScoreFormat.format(value()) else op(defaultFormat)
}

@KMixin<AdvancementProgress>(Side.Client)
abstract class BacapScoreProgressCustomizer {

    @Extension
    fun getColoredProgressText(): Component? {
        if (criteria.isEmpty()) return null
        val total = requirements.size().takeIf { it > 1 } ?: return null
        val completed = BacapScoreFormat.format(countCompletedRequirements())
        return Component.translatable("advancements.progress", completed, total)
    }

    @KShadow(PRIVATE, FINAL)
    abstract val criteria: Map<String, CriterionProgress>

    @KShadow(PRIVATE)
    abstract val requirements: AdvancementRequirements

    @KShadow(PRIVATE)
    abstract fun countCompletedRequirements(): Int
}

@KMixin<DeathScreen>(Side.Client)
abstract class BacapGameOverScoreCustomizer {

    @ModifyExpressionValue(
        method = ["<init>"],
        at = [At(
            value = "INVOKE",
            target = "Lnet/minecraft/network/chat/Component;translatable(Ljava/lang/String;[Ljava/lang/Object;)Lnet/minecraft/network/chat/MutableComponent;"
        )]
    )
    fun customizeScore(original: MutableComponent): MutableComponent {
        if (!hardcore) return original
        val clientAdvancements = player.connection.advancements
        val advancementLegendProgress = clientAdvancements.getProgressFor(ADVANCEMENT_LEGEND_ID)
            ?.getColoredProgressText()
            ?: return original
        return CommonComponents.optionNameValue(VanillaLang.advancements, advancementLegendProgress)
    }

    @KShadow(PRIVATE, FINAL)
    abstract val hardcore: Boolean

    @KShadow(PRIVATE, FINAL)
    abstract val player: LocalPlayer

    companion object {
        val ADVANCEMENT_LEGEND_ID = Identifier.fromNamespaceAndPath("blazeandcave", "bacap/advancement_legend")
    }
}
