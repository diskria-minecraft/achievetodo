package io.github.diskria.achievetodo.features.advancements.fixes

import com.llamalad7.mixinextras.injector.ModifyExpressionValue
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation
import com.mojang.blaze3d.platform.InputConstants
import io.github.diskria.achievetodo.AchieveToDoMod
import io.github.diskria.achievetodo.datagen.AbilitiesTabGenerator
import io.github.diskria.achievetodo.extensions.Op
import io.github.diskria.achievetodo.extensions.id
import io.github.diskria.achievetodo.extensions.invoke
import io.github.diskria.achievetodo.features.advancements.isVertical
import io.github.diskria.achievetodo.overrides.minecraft
import io.github.diskria.achievetodo.overrides.setInitialFocus
import io.github.diskria.lapis.annotations.KMixin
import io.github.diskria.lapis.annotations.KShadow
import io.github.diskria.lapis.annotations.Origin
import io.github.diskria.lapis.annotations.Side
import net.minecraft.advancements.AdvancementHolder
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.events.GuiEventListener
import net.minecraft.client.gui.screens.advancements.AdvancementTab
import net.minecraft.client.gui.screens.advancements.AdvancementsScreen
import net.minecraft.client.multiplayer.ClientAdvancements
import net.minecraft.resources.Identifier
import net.minecraft.util.Mth
import org.spongepowered.asm.mixin.injection.At
import javax.lang.model.element.Modifier

@KMixin<AdvancementsScreen>(Side.Client)
abstract class AdvancementsScreenFixes(@Origin private val screen: AdvancementsScreen) {

    private var isRemoved = false
    private var lastFocused: GuiEventListener? = null

    @WrapMethod(method = ["init"])
    fun resetRemovedStateOnInit(op: Op<Unit>) {
        isRemoved = false
        lastFocused = null
        op()
    }

    @WrapMethod(method = ["removed"])
    fun saveStateOnRemove(op: Op<Unit>) {
        lastFocused = screen.focused
        isRemoved = true
        tabs.values.forEach { it.saveScroll() }
        op()
    }

    @WrapMethod(method = ["repositionElements"])
    fun restoreStateAfterReturn(op: Op<Unit>) {
        op()
        if (!isRemoved) return
        isRemoved = false
        advancements.setListener(screen)
        selectedTab?.let { advancements.setSelectedTab(it.rootAdvancement, true) }
        val widgetToFocus = lastFocused?.takeIf { it in screen.children() }
        lastFocused = null
        if (widgetToFocus != null) {
            if (screen.focused === widgetToFocus && !widgetToFocus.isFocused) {
                screen.focused = null
            }
            screen.focused = widgetToFocus
        } else {
            screen.setInitialFocus()
        }
    }

    @WrapOperation(
        method = ["mouseScrolled(DDDD)Z"],
        at = [At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/screens/advancements/AdvancementTab;scroll(DD)V"
        )]
    )
    fun AdvancementsScreen.horizontalScrollByShift(tab: AdvancementTab, x: Double, y: Double, op: Op<Unit>) =
        if (minecraft.hasShiftDown()) op(tab, y, 0.0) else op(tab, x, y)

    @ModifyExpressionValue(
        method = ["extractWindow"],
        at = [At(
            value = "INVOKE",
            target = "Ljava/util/Map;values()Ljava/util/Collection;",
            ordinal = 0
        )]
    )
    fun sortTabsRender(tabs: Collection<AdvancementTab>): Collection<AdvancementTab> {
        val selected = selectedTab
        return tabs.sortedWith(compareBy<AdvancementTab> { it === selected }.thenBy { it.type.isVertical })
    }

    @WrapOperation(
        method = ["init", "onAdvancementsUpdated"],
        at = [At(value = "INVOKE:LAST", target = "Ljava/util/Iterator;next()Ljava/lang/Object;")]
    )
    fun pickFirstTabOnFallback(iterator: Iterator<AdvancementTab>, op: Op<Any>): Any =
        tabs.values.firstOrNull { it.id == lastSelectedTabId }
            ?: iterator.asSequence().minWith(compareBy({ it.type.ordinal }, { it.index }))

    @WrapMethod(method = ["onSelectedTabChanged"])
    fun rememberSelectedTab(selectedTab: AdvancementHolder?, op: Op<Unit>) {
        op(selectedTab)
        selectedTab?.let { lastSelectedTabId = it.id }
    }

    @WrapMethod(method = ["extractRenderState"])
    fun extractPixelPerfectCursor(graphics: GuiGraphicsExtractor, op: Op<Unit>) {
        op(graphics)
        if (!AchieveToDoMod.DEBUG) return
        if (!InputConstants.isKeyDown(InputConstants.KEY_F24)) return
        val mouseX = graphics.mouseX()
        val mouseY = graphics.mouseY()
        val hue = (System.currentTimeMillis() % 1500L) / 1500f
        val color = 0xFF000000.toInt() or Mth.hsvToRgb(hue, 1f, 1f)
        graphics.nextStratum()
        graphics.fill(mouseX, mouseY, mouseX + 1, mouseY + 1, color)
    }

    @KShadow(Modifier.PRIVATE, Modifier.FINAL)
    abstract val tabs: Map<AdvancementHolder, AdvancementTab>

    @KShadow(Modifier.PRIVATE)
    abstract val selectedTab: AdvancementTab?

    @KShadow(Modifier.PRIVATE, Modifier.FINAL)
    abstract val advancements: ClientAdvancements

    companion object {
        var lastSelectedTabId = AbilitiesTabGenerator.TAB_ID
        val savedScrolls = mutableMapOf<Identifier, Pair<Double?, Double?>>()
    }
}
