package io.github.diskria.achievetodo.utils

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation
import com.llamalad7.mixinextras.sugar.Local
import com.mojang.renderpearl.api.textures.GpuSampler
import com.mojang.renderpearl.api.textures.GpuTextureView
import io.github.diskria.achievetodo.extensions.Op
import io.github.diskria.achievetodo.extensions.invoke
import io.github.diskria.lapis.annotations.*
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.GuiPipeline
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.gui.render.GuiRenderer
import net.minecraft.client.gui.render.TextureSetup
import net.minecraft.client.renderer.state.gui.BlitRenderState
import net.minecraft.client.renderer.state.gui.GuiItemRenderState
import net.minecraft.client.renderer.state.gui.GuiRenderState
import net.minecraft.client.renderer.state.gui.GuiTextRenderState
import net.minecraft.util.ARGB
import net.minecraft.util.FormattedCharSequence
import org.joml.Matrix3x2fc
import org.spongepowered.asm.mixin.Mixin
import org.spongepowered.asm.mixin.injection.At
import javax.lang.model.element.Modifier.FINAL
import javax.lang.model.element.Modifier.PRIVATE

@KMixin<GuiGraphicsExtractor>(Side.Client)
abstract class ItemAlphaSupportGraphics {

    @Extension
    var itemTempAlpha: Float? = null

    @Extension
    var itemTempTint: Int? = null

    @Extension
    var spriteTempAlpha: Float? = null

    @Extension
    var spriteTempTint: Int? = null

    @Extension
    var textTempDropShadow: Boolean? = null

    @WrapMethod(method = ["innerBlit(Lnet/minecraft/client/gui/GuiPipeline;Lcom/mojang/renderpearl/api/textures/GpuTextureView;Lcom/mojang/renderpearl/api/textures/GpuSampler;IIIIFFFFI)V"])
    fun fadeBlit(
        pipeline: GuiPipeline,
        textureView: GpuTextureView,
        sampler: GpuSampler,
        x0: Int, y0: Int,
        x1: Int, y1: Int,
        u0: Float, u1: Float,
        v0: Float, v1: Float,
        color: Int,
        op: Op<Unit>
    ) {
        var finalColor = color
        spriteTempAlpha?.let { finalColor = ARGB.multiply(finalColor, ARGB.white(it)) }
        spriteTempTint?.let { finalColor = ARGB.multiply(finalColor, it) }
        op(pipeline, textureView, sampler, x0, y0, x1, y1, u0, u1, v0, v1, finalColor)
    }

    @WrapOperation(
        method = ["item(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/ItemStack;III)V"],
        at = [At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/state/gui/GuiRenderState;addItem(Lnet/minecraft/client/renderer/state/gui/GuiItemRenderState;)V"
        )]
    )
    fun attachItemAlpha(guiState: GuiRenderState, guiItemState: GuiItemRenderState, op: Op<Unit>) {
        guiItemState.tempAlpha = itemTempAlpha
        guiItemState.tempTint = itemTempTint
        op(guiState, guiItemState)
    }
}

@KMixin<GuiItemRenderState>(Side.Client)
abstract class ItemAlphaSupportRenderState {
    @Extension
    var tempAlpha: Float? = null

    @Extension
    var tempTint: Int? = null
}

@KMixin<GuiRenderer>(Side.Client)
abstract class ItemAlphaSupportRenderer {

    @WrapOperation(
        method = ["submitBlitFromItemAtlas"],
        at = [At(value = "NEW", target = "net/minecraft/client/renderer/state/gui/BlitRenderState")]
    )
    context(
        @Local(argsOnly = true, name = ["itemState"]) guiItemState: GuiItemRenderState,
    )
    fun applyItemTempAlpha(
        pipeline: GuiPipeline,
        textureSetup: TextureSetup,
        pose: Matrix3x2fc,
        x0: Int, y0: Int,
        x1: Int, y1: Int,
        u0: Float, u1: Float,
        v0: Float, v1: Float,
        color: Int,
        scissorArea: ScreenRectangle?,
        bounds: ScreenRectangle?,
        op: Op<BlitRenderState>
    ): BlitRenderState {
        val alpha = guiItemState.tempAlpha
        val tint = guiItemState.tempTint
        val finalColor = if (alpha != null || tint != null) {
            val baseAlpha = alpha ?: 1f
            val a = baseAlpha * (tint?.let { ARGB.alpha(it) / 255f } ?: 1f)
            val r = a * (tint?.let { ARGB.red(it) / 255f } ?: 1f)
            val g = a * (tint?.let { ARGB.green(it) / 255f } ?: 1f)
            val b = a * (tint?.let { ARGB.blue(it) / 255f } ?: 1f)
            ARGB.colorFromFloat(a, r, g, b)
        } else {
            color
        }
        return op(pipeline, textureSetup, pose, x0, y0, x1, y1, u0, u1, v0, v1, finalColor, scissorArea, bounds)
    }
}

@KMixin<GuiRenderState>(Side.Client)
abstract class StratumNavigationGuiRenderState {

    private val poppedStrata = ArrayDeque<Any>()

    @Extension
    fun previousStratum(): Boolean {
        if (strata.size < 2) {
            return false
        }
        poppedStrata.addLast(strata.removeAt(strata.lastIndex))
        lastElementBounds = null
        return true
    }

    @WrapMethod(method = ["nextStratum"])
    fun restoreOrNextStratum(op: Op<Unit>) {
        if (poppedStrata.isNotEmpty()) {
            strata.add(poppedStrata.removeLast())
            lastElementBounds = null
            return
        }
        op()
    }

    @WrapMethod(method = ["reset"])
    fun clearPoppedStrata(op: Op<Unit>) {
        poppedStrata.clear()
        op()
    }

    @KShadow(PRIVATE, FINAL)
    abstract val strata: MutableList<Any>

    @KShadow(PRIVATE)
    abstract var lastElementBounds: ScreenRectangle?
}

@KMixin<Nothing>(Side.Client)
@Mixin(targets = [$$"net.minecraft.client.gui.GuiGraphicsExtractor$RenderingTextCollector"])
abstract class TextShadowSupportCollector {

    @WrapOperation(
        method = [$$"accept(Lnet/minecraft/client/gui/TextAlignment;IILnet/minecraft/client/gui/ActiveTextCollector$Parameters;Lnet/minecraft/util/FormattedCharSequence;)V"],
        at = [At(value = "NEW", target = "net/minecraft/client/renderer/state/gui/GuiTextRenderState")]
    )
    fun overrideTextTempDropShadow(
        font: Font,
        text: FormattedCharSequence,
        pose: Matrix3x2fc,
        x: Int, y: Int,
        color: Int,
        backgroundColor: Int,
        dropShadow: Boolean,
        includeEmpty: Boolean,
        scissor: ScreenRectangle?,
        op: Op<GuiTextRenderState>
    ) = op(
        font,
        text,
        pose,
        x, y,
        color,
        backgroundColor,
        graphics.textTempDropShadow ?: dropShadow,
        includeEmpty,
        scissor
    )

    @MappingName("this$0")
    @KShadow(FINAL)
    abstract val graphics: GuiGraphicsExtractor
}

inline fun GuiGraphicsExtractor.withItemTempAlpha(alpha: Float, block: () -> Unit) {
    val previous = itemTempAlpha
    itemTempAlpha = alpha
    try {
        block()
    } finally {
        itemTempAlpha = previous
    }
}

inline fun GuiGraphicsExtractor.withItemTempTint(tint: Int, block: () -> Unit) {
    val previous = itemTempTint
    itemTempTint = tint
    try {
        block()
    } finally {
        itemTempTint = previous
    }
}

inline fun GuiGraphicsExtractor.withSpriteTempAlpha(alpha: Float, block: () -> Unit) {
    val previous = spriteTempAlpha
    spriteTempAlpha = alpha
    try {
        block()
    } finally {
        spriteTempAlpha = previous
    }
}

inline fun GuiGraphicsExtractor.withSpriteTempTint(tint: Int, block: () -> Unit) {
    val previous = spriteTempTint
    spriteTempTint = tint
    try {
        block()
    } finally {
        spriteTempTint = previous
    }
}

inline fun GuiGraphicsExtractor.withTextDropShadow(dropShadow: Boolean, block: () -> Unit) {
    val previous = textTempDropShadow
    textTempDropShadow = dropShadow
    try {
        block()
    } finally {
        textTempDropShadow = previous
    }
}

inline fun <R> GuiGraphicsExtractor.withPreviousStratum(block: () -> R): R {
    val steppedBack = guiRenderState.previousStratum()
    return try {
        block()
    } finally {
        if (steppedBack) {
            guiRenderState.nextStratum()
        }
    }
}

inline fun <R> GuiGraphicsExtractor.withNextStratum(block: () -> R): R {
    nextStratum()
    return try {
        block()
    } finally {
        guiRenderState.previousStratum()
    }
}
