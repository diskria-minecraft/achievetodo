package io.github.diskria.achievetodo.extensions

import com.llamalad7.mixinextras.injector.wrapoperation.Operation
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable

typealias Op<R> = Operation<R>
typealias Cancel = CallbackInfo
typealias Return<R> = CallbackInfoReturnable<R>

operator fun <R> Op<R>.invoke(vararg args: Any?): R = call(*args)

operator fun Cancel.invoke() {
    cancel()
}

operator fun <R> Return<R>.invoke(value: R) {
    returnValue = value
}
