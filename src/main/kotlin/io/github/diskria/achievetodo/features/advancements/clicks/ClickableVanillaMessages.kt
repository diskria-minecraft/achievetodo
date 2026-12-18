package io.github.diskria.achievetodo.features.advancements.clicks

import com.llamalad7.mixinextras.injector.ModifyReturnValue
import com.llamalad7.mixinextras.sugar.Local
import io.github.diskria.achievetodo.extensions.isDisplayable
import io.github.diskria.achievetodo.features.advancements.flashing.withAdvancementClickAction
import io.github.diskria.lapis.annotations.KMixin
import io.github.diskria.lapis.annotations.Side
import net.minecraft.advancements.Advancement
import net.minecraft.advancements.AdvancementHolder
import net.minecraft.network.chat.Component
import org.spongepowered.asm.mixin.injection.At

@KMixin<Advancement>(Side.Common)
abstract class ClickableVanillaMessages {
    companion object {
        @ModifyReturnValue(
            method = ["name(Lnet/minecraft/advancements/AdvancementHolder;)Lnet/minecraft/network/chat/Component;"],
            at = [At("RETURN")]
        )
        context(
            @Local(argsOnly = true) holder: AdvancementHolder
        )
        fun makeNameClickable(original: Component): Component =
            if (holder.isDisplayable) {
                original.withAdvancementClickAction(holder.id)
            } else {
                original
            }
    }
}
