package io.github.diskria.achievetodo.features.advancements

import com.mojang.blaze3d.platform.NativeImage
import net.minecraft.advancements.AdvancementType
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.GuiPipeline
import net.minecraft.client.gui.screens.advancements.AdvancementTabType
import net.minecraft.client.gui.screens.advancements.AdvancementTabType.*
import net.minecraft.client.gui.screens.advancements.AdvancementWidget
import net.minecraft.client.gui.screens.advancements.AdvancementsScreen
import net.minecraft.client.renderer.texture.SpriteContents
import net.minecraft.client.renderer.texture.TextureAtlasSprite
import net.minecraft.client.resources.metadata.animation.FrameSize
import net.minecraft.client.resources.metadata.gui.GuiSpriteScaling
import net.minecraft.resources.Identifier

object AdvancementsScreenTexture {

    val ID = Identifier.withDefaultNamespace("textures/gui/advancements/window.png")
    const val WIDTH = 256
    const val HEIGHT = 256
    val SPRITE = TextureAtlasSprite(
        ID,
        SpriteContents(ID, FrameSize(Window.WIDTH, Window.HEIGHT), NativeImage(WIDTH, HEIGHT, false)),
        WIDTH, HEIGHT,
        0, 0,
        0,
    )
    val NINE_SLICE = GuiSpriteScaling.NineSlice(
        Window.WIDTH, Window.HEIGHT,
        GuiSpriteScaling.NineSlice.Border(
            Tree.HORIZONTAL_MARGIN + Tree.SHADOW_VIGNETTE_SIZE,
            Tree.TOP_MARGIN + Tree.SHADOW_VIGNETTE_SIZE,
            Tree.HORIZONTAL_MARGIN + Tree.SHADOW_VIGNETTE_SIZE,
            Tree.BOTTOM_MARGIN + Tree.SHADOW_VIGNETTE_SIZE,
        ),
        true,
    )

    object Window {
        const val WIDTH = AdvancementsScreen.WINDOW_WIDTH
        const val HEIGHT = AdvancementsScreen.WINDOW_HEIGHT
        const val BEVEL_SIZE = 3
        const val HEADER_HEIGHT = Tree.TOP_MARGIN - BEVEL_SIZE - Tree.BORDER_SIZE
    }

    object Tree {
        const val WIDTH = AdvancementsScreen.WINDOW_INSIDE_WIDTH
        const val HEIGHT = AdvancementsScreen.WINDOW_INSIDE_HEIGHT
        const val BORDER_SIZE = 1
        const val HORIZONTAL_MARGIN = 9
        const val BOTTOM_MARGIN = 9
        const val TOP_MARGIN = 18
        const val SHADOW_VIGNETTE_SIZE = 6
        const val PADDING = 3
    }

    object Tab {
        const val OVERLAP = 4
        val HORIZONTAL_PROTRUSION = LEFT.width - OVERLAP
        val VERTICAL_PROTRUSION = ABOVE.height - OVERLAP
    }

    object Widget {
        const val FRAME_SIZE = 26

        object TitleBox {
            const val CAP_WIDTH = 3
            const val TEXT_GAP = 3
            const val VERTICAL_PADDING = 3
        }
    }

    enum class ReusablePixel(
        val u: Int,
        val v: Int,
        val texture: Identifier = ID,
        val textureWidth: Int = WIDTH,
        val textureHeight: Int = HEIGHT,
    ) {
        HIGHLIGHT(Window.BEVEL_SIZE, Window.BEVEL_SIZE),
        SHADOW(Window.WIDTH - 1 - Window.BEVEL_SIZE, Window.HEIGHT - 1 - Window.BEVEL_SIZE),
        GOLD(
            u = 3,
            v = 5,
            texture = Identifier.withDefaultNamespace("textures/gui/sprites/advancements/box_obtained.png"),
            textureWidth = Widget.FRAME_SIZE,
            textureHeight = Widget.FRAME_SIZE,
        ),
    }
}

val AdvancementWidget.frameSpritePadH
    get() = when (display.type) {
        AdvancementType.TASK -> 1
        AdvancementType.GOAL -> 2
        AdvancementType.CHALLENGE -> 0
    }

val AdvancementWidget.frameSpritePadV
    get() = when (display.type) {
        AdvancementType.TASK -> 1
        else -> 0
    }

val AdvancementTabType.iconOffsetX
    get() = when (this) {
        ABOVE, BELOW, RIGHT -> 6
        LEFT -> 10
    }

val AdvancementTabType.iconOffsetY
    get() = when (this) {
        ABOVE -> 9
        BELOW -> 6
        LEFT, RIGHT -> 5
    }

val AdvancementTabType.isVertical get() = this == ABOVE || this == BELOW

fun AdvancementsScreenTexture.ReusablePixel.draw(graphics: GuiGraphicsExtractor, x: Int, y: Int) {
    graphics.blit(
        GuiPipeline.TEXTURED,
        texture,
        x, y,
        u.toFloat(), v.toFloat(),
        1, 1,
        textureWidth, textureHeight,
    )
}
