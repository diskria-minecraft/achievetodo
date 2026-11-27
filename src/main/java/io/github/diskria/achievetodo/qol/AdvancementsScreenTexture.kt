package io.github.diskria.achievetodo.qol

import com.mojang.blaze3d.platform.NativeImage
import net.minecraft.advancements.AdvancementType
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.advancements.AdvancementTabType
import net.minecraft.client.gui.screens.advancements.AdvancementWidget
import net.minecraft.client.gui.screens.advancements.AdvancementsScreen
import net.minecraft.client.renderer.RenderPipelines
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
        const val PADDING = 2
    }

    object Tab {
        const val OVERLAP = 4
        val HORIZONTAL_PROTRUSION = AdvancementTabType.LEFT.width - OVERLAP
        val VERTICAL_PROTRUSION = AdvancementTabType.ABOVE.height - OVERLAP
    }

    object Widget {
        const val FRAME_SPRITE_SIZE = 26
        const val FRAME_ITEM_MAX_SIZE = 28
        const val FRAME_X_OFFSET = 3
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
            textureWidth = Widget.FRAME_SPRITE_SIZE,
            textureHeight = Widget.FRAME_SPRITE_SIZE,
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

fun AdvancementsScreenTexture.ReusablePixel.draw(graphics: GuiGraphicsExtractor, x: Int, y: Int) {
    graphics.blit(
        RenderPipelines.GUI_TEXTURED,
        texture,
        x, y,
        u.toFloat(), v.toFloat(),
        1, 1,
        textureWidth, textureHeight,
    )
}
