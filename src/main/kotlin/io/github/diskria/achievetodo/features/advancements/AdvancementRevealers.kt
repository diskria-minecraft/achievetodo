package io.github.diskria.achievetodo.features.advancements

import com.llamalad7.mixinextras.injector.ModifyExpressionValue
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation
import com.llamalad7.mixinextras.sugar.Local
import io.github.diskria.achievetodo.config.ModServerConfig
import io.github.diskria.achievetodo.datagen.AbilitiesTabGenerator
import io.github.diskria.achievetodo.extensions.Op
import io.github.diskria.achievetodo.extensions.hasAnyDone
import io.github.diskria.achievetodo.extensions.invoke
import io.github.diskria.achievetodo.extensions.visibleDisplay
import io.github.diskria.lapis.annotations.KMixin
import io.github.diskria.lapis.annotations.Side
import it.unimi.dsi.fastutil.Stack
import it.unimi.dsi.fastutil.objects.ObjectArrayList
import net.minecraft.advancements.AdvancementNode
import net.minecraft.server.advancements.AdvancementVisibilityEvaluator
import org.spongepowered.asm.mixin.injection.At
import java.util.function.Predicate

@KMixin<AdvancementVisibilityEvaluator>(Side.Common)
abstract class AdvancementsRevealer {
    companion object {
        @ModifyExpressionValue(
            method = [$$"evaluateVisibility(Lnet/minecraft/advancements/AdvancementNode;Ljava/util/function/Predicate;Lnet/minecraft/server/advancements/AdvancementVisibilityEvaluator$Output;)V"],
            at = [At(value = "CONSTANT", args = ["intValue=2"])]
        )
        fun cancelStackPadding(original: Int) = if (revealMode != null) -1 else original

        @Suppress("SpellCheckingInspection")
        @ModifyExpressionValue(
            method = ["evaluateVisiblityForUnfinishedNode"], at = [At(value = "CONSTANT", args = ["intValue=2"])]
        )
        context(
            @Local(argsOnly = true, name = ["ascendants"]) ascendants: Stack<*>,
        )
        fun resolveRevealDepth(original: Int): Int {
            if (ascendants !is ObjectArrayList<*>) return original
            val revealMode = revealMode ?: return original
            val candidate = if (revealMode >= 0) revealMode else original
            return minOf(candidate, ascendants.lastIndex)
        }

        @WrapOperation(
            method = [$$"evaluateVisibility(Lnet/minecraft/advancements/AdvancementNode;Lit/unimi/dsi/fastutil/Stack;Ljava/util/function/Predicate;Lnet/minecraft/server/advancements/AdvancementVisibilityEvaluator$Output;)Z"],
            at = [At(value = "INVOKE", target = "Ljava/util/function/Predicate;test(Ljava/lang/Object;)Z")]
        )
        fun resolveTabReveal(isDone: Predicate<*>, node: Any, op: Op<Boolean>): Boolean {
            if (op(isDone, node)) return true
            val revealMode = revealMode
            if (node !is AdvancementNode) return false
            val advancementId = node.holder().id

            val rootNode = node.root()
            val tabId = rootNode.holder().id
            val display = node.visibleDisplay
            return when {
                tabId == BacapAdvancements.MAIN_TAB_ID || tabId == AbilitiesTabGenerator.TAB_ID -> true
                advancementId == BacapAdvancements.STATISTICS_TAB_ANTICHEAT -> op(isDone, rootNode)
                display == null || display.hidden -> false
                revealMode == -1 -> rootNode.hasAnyDone { op(isDone, it) }
                else -> revealMode == -2
            }
        }
    }
}

private val revealMode get() = ModServerConfig.current?.advancementsRevealMode
