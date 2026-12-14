package io.github.diskria.achievetodo.utils

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod
import io.github.diskria.achievetodo.extensions.Op
import io.github.diskria.achievetodo.extensions.invoke
import io.github.diskria.lapis.annotations.*
import net.minecraft.advancements.AdvancementHolder
import net.minecraft.client.gui.screens.advancements.AdvancementTab
import net.minecraft.client.gui.screens.advancements.AdvancementWidget
import net.minecraft.resources.Identifier
import javax.lang.model.element.Modifier.*

@KMixin<AdvancementTab>(Side.Client)
abstract class AdvancementTabExtensions(@Origin val tab: AdvancementTab) {

    @Extension
    fun resetContents() {
        widgets.clear()
        widgets[root.advancement] = root.apply { clearChildren() }
        resetHovered()
        minX = Int.MAX_VALUE
        minY = Int.MAX_VALUE
        maxX = Int.MIN_VALUE
        maxY = Int.MIN_VALUE
        setScroll(0.toDouble(), 0.toDouble())
        resetCentered()
    }

    @Extension
    fun resetHovered() {
        hovered = null
        fade = 0f
    }

    @Extension
    fun markCentered() {
        centered = true
    }

    @Extension
    fun resetCentered() {
        centered = false
    }

    @Extension
    fun scrollTo(x: Double, y: Double) {
        val dx = -(scrollX + x)
        val dy = -(scrollY + y)
        scrollBy(dx, dy)
    }

    @Extension
    fun setScroll(x: Double, y: Double) {
        scrollX = x
        scrollY = y
    }

    @Extension
    fun getWidget(advancementId: Identifier): AdvancementWidget? =
        widgets.entries.firstOrNull { (advancement, _) -> advancement.id == advancementId }?.value

    @WrapMethod(method = ["addWidget"])
    fun onAddWidget(widget: AdvancementWidget, op: Op<Unit>) {
        widget.tab = tab
        op(widget)
    }

    @KShadow(PRIVATE, FINAL)
    abstract val root: AdvancementWidget

    @KShadow(PRIVATE, FINAL)
    abstract val widgets: MutableMap<AdvancementHolder, AdvancementWidget>

    @KShadow(PRIVATE)
    abstract var scrollX: Double

    @MappingName("scrollY")
    @KShadow(PRIVATE)
    abstract var scrollYInternal: Double

    @Extension
    var scrollY: Double
        get() = scrollYInternal
        set(value) {
            scrollYInternal = value
        }

    @KShadow(PRIVATE)
    abstract var minX: Int

    @KShadow(PRIVATE)
    abstract var minY: Int

    @KShadow(PRIVATE)
    abstract var maxX: Int

    @KShadow(PRIVATE)
    abstract var maxY: Int

    @MappingName("fade")
    @KShadow(PRIVATE)
    abstract var fadeInternal: Float

    @Extension
    var fade: Float
        get() = fadeInternal
        set(value) {
            fadeInternal = value
        }

    @KShadow(PRIVATE)
    abstract var centered: Boolean

    @MappingName("hovered")
    @KShadow(PRIVATE)
    abstract var hoveredInternal: AdvancementWidget?

    @Extension
    var hovered: AdvancementWidget?
        get() = hoveredInternal
        set(value) {
            hoveredInternal = value
        }

    @MappingName("scroll")
    @KShadow(PUBLIC)
    abstract fun scrollBy(dx: Double, dy: Double)
}
