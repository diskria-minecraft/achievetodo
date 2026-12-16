package io.github.diskria.achievetodo.features.bacap

import com.llamalad7.mixinextras.injector.ModifyReturnValue
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod
import com.llamalad7.mixinextras.sugar.Local
import com.mojang.brigadier.context.CommandContext
import io.github.diskria.achievetodo.BacapLang
import io.github.diskria.achievetodo.extensions.Op
import io.github.diskria.achievetodo.extensions.invoke
import io.github.diskria.achievetodo.extensions.withFooterStyle
import io.github.diskria.achievetodo.features.advancements.flashing.FlashClickEvent
import io.github.diskria.lapis.annotations.*
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.ExecutionCommandSource
import net.minecraft.commands.arguments.ComponentArgument
import net.minecraft.commands.execution.ExecutionContext
import net.minecraft.commands.execution.Frame
import net.minecraft.commands.execution.tasks.CallFunction
import net.minecraft.commands.functions.InstantiatedFunction
import net.minecraft.commands.functions.MacroFunction
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.*
import net.minecraft.network.chat.contents.NbtContents
import net.minecraft.network.chat.contents.ObjectContents
import net.minecraft.network.chat.contents.SelectorContents
import net.minecraft.network.chat.contents.TranslatableContents
import net.minecraft.resources.Identifier
import org.spongepowered.asm.mixin.injection.At
import javax.lang.model.element.Modifier.FINAL
import javax.lang.model.element.Modifier.PRIVATE
import kotlin.jvm.optionals.getOrNull

@KMixin<ComponentArgument>(Side.Common)
abstract class BacapAdvancementDoneMessageCustomizer {
    companion object {
        @ModifyReturnValue(method = ["getRawComponent"], at = [At("RETURN")])
        context(
            @Local(argsOnly = true, name = ["context"]) context: CommandContext<CommandSourceStack>,
        )
        fun customizeAdvancementDoneMessage(original: Component): Component {
            val doneAdvancementId = context.source.doneAdvancementId ?: return original
            val doneAdvancement = context.source.server.advancements[doneAdvancementId] ?: return original
            val flashAdvancement = FlashClickEvent.create(doneAdvancementId) ?: return original
            if (doneAdvancement.value.isRoot) {
                val translateKey = (original.contents as? TranslatableContents)?.key ?: return original
                val (tabName) = BacapLang.TAB_UNLOCKED_REGEX.matchEntire(translateKey)?.destructured
                    ?: return original
                return original.copy().withStyle {
                    val showTooltip = HoverEvent.ShowText(
                        BacapLang.formatTab(tabName).withFooterStyle().append(FlashClickEvent.clickableTip)
                    )
                    it.withHoverEvent(showTooltip).withClickEvent(flashAdvancement)
                }
            }
            return original.withClickableHover(flashAdvancement)
        }

        private fun Component.withClickableHover(clickEvent: ClickEvent): Component {
            val result = MutableComponent.create(contents.transform(clickEvent))
            result.style = run {
                if (style.clickEvent != null) return@run style
                val originalText = (style.hoverEvent as? HoverEvent.ShowText)?.value ?: return@run style
                val showTooltip = HoverEvent.ShowText(
                    originalText.copy().append(FlashClickEvent.clickableTip)
                )
                style.withHoverEvent(showTooltip).withClickEvent(clickEvent)
            }
            siblings.forEach { result.append(it.withClickableHover(clickEvent)) }
            return result
        }

        private fun ComponentContents.transform(clickEvent: ClickEvent) = when (this) {
            is TranslatableContents -> {
                val args = args.map { if (it is Component) it.withClickableHover(clickEvent) else it }.toTypedArray()
                TranslatableContents(key, fallback, args)
            }

            is SelectorContents -> {
                val separator = separator.map { it.withClickableHover(clickEvent) }
                SelectorContents(selector, separator)
            }

            is NbtContents -> {
                val separator = separator.map { it.withClickableHover(clickEvent) }
                NbtContents(nbtPath, interpreting, plain, separator, dataSource)
            }

            is ObjectContents -> {
                val fallback = fallback.map { it.withClickableHover(clickEvent) }
                ObjectContents(contents, fallback)
            }

            else -> this
        }
    }
}

@KMixin<CommandSourceStack>(Side.Common)
abstract class BacapAdvancementDoneCommandScope(@Origin val current: CommandSourceStack) {

    @Extension
    var doneAdvancementId: Identifier? = null

    @Extension
    fun withDoneAdvancementId(id: Identifier): CommandSourceStack {
        val baseCallback = current.callback()
        return current.withCallback { success, result ->
            baseCallback.onResult(success, result)
        }.apply { doneAdvancementId = id }
    }

    @ModifyReturnValue(
        method = [
            "withSource",
            "withLevel",
            "withEntity",
            "withAnchor",
            "withPosition",
            "withRotation",
            "withPermission",
            "withSigningContext",
            "withSuppressedOutput",
            "withCallback(Lnet/minecraft/commands/CommandResultCallback;)Lnet/minecraft/commands/CommandSourceStack;",
        ],
        at = [At("RETURN")]
    )
    fun preserveDoneAdvancementId(changed: CommandSourceStack): CommandSourceStack =
        changed.apply { doneAdvancementId = current.doneAdvancementId }
}

@KMixin<CallFunction<*>>(Side.Common)
abstract class BacapAdvancementDoneCallScope {

    @WrapMethod(method = ["execute"])
    fun bindDoneAdvancementId(stack: ExecutionCommandSource<*>, exec: ExecutionContext<*>, frame: Frame, op: Op<Unit>) {
        if (stack !is CommandSourceStack) return op(stack, exec, frame)
        val doneAdvancementFunction = function as? BacapAdvancementDoneMacro ?: return op(stack, exec, frame)
        op(stack.withDoneAdvancementId(doneAdvancementFunction.advancementId), exec, frame)
    }

    @KShadow(PRIVATE, FINAL)
    abstract val function: InstantiatedFunction<*>
}

@KMixin<MacroFunction<*>>(Side.Common)
abstract class BacapAdvancementDoneMacroScope {
    @ModifyReturnValue(method = ["instantiate"], at = [At("TAIL")])
    context(
        @Local(argsOnly = true, name = ["arguments"]) arguments: CompoundTag?,
    )
    fun MacroFunction<*>.initFunction(original: InstantiatedFunction<*>): InstantiatedFunction<*> {
        if (arguments == null || id() != BacapAdvancementDoneMacro.ID) return original
        val rawId = arguments.getString(BacapAdvancementDoneMacro.ADV_ID_ARGUMENT).getOrNull() ?: return original
        val advancementId = Identifier.tryParse(rawId) ?: return original
        return BacapAdvancementDoneMacro(original, advancementId)
    }
}

private class BacapAdvancementDoneMacro<T : Any>(
    delegate: InstantiatedFunction<T>,
    val advancementId: Identifier,
) : InstantiatedFunction<T> by delegate {
    companion object {
        val ID = Identifier.fromNamespaceAndPath("bacap_rewards", "advancement_made_macro")
        const val ADV_ID_ARGUMENT = "adv_id"
    }
}
