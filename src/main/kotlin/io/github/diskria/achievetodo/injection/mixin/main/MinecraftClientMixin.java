//package io.github.diskria.achievetodo.injection.mixin.client;
//
//import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
//import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
//import io.github.diskria.achievetodo.ability.AbilityType;
//import io.github.diskria.achievetodo.client.AchieveToDoClient;
//import io.github.diskria.achievetodo.injection.extension.client.CreateWorldScreenExtension;
//import io.github.diskria.achievetodo.injection.extension.client.MovementTutorialStepHandlerExtension;
//import net.minecraft.client.Minecraft;
//import net.minecraft.client.player.LocalPlayer;
//import org.jetbrains.annotations.NotNull;
//import org.jetbrains.annotations.Nullable;
//import org.spongepowered.asm.mixin.Mixin;
//import org.spongepowered.asm.mixin.Shadow;
//import org.spongepowered.asm.mixin.injection.At;
//import org.spongepowered.asm.mixin.injection.Inject;
//import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
//
//@Mixin(Minecraft.class)
//public class MinecraftClientMixin {
//
//    @WrapOperation(
//        method = "handleInputEvents",
//        at = @At(
//            value = "INVOKE",
//            target = "Lnet/minecraft/client/option/KeyBinding;wasPressed()Z",
//            ordinal = 4
//        )
//    )
//    public boolean lockInventory(KeyBinding keyBinding, @NotNull Operation<Boolean> original) {
//        return original.call(keyBinding) && !AchieveToDoClient.isAbilityLocked(AbilityType.OPEN_INVENTORY);
//    }
//}
