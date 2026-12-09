package io.github.diskria.achievetodo.utils

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod
import io.github.diskria.achievetodo.extensions.Op
import io.github.diskria.achievetodo.extensions.invoke
import io.github.diskria.achievetodo.qol.treeHeight
import io.github.diskria.achievetodo.qol.treeWidth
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
        setMin(Int.MAX_VALUE, Int.MAX_VALUE)
        setMax(Int.MIN_VALUE, Int.MIN_VALUE)
        setScroll(0.toDouble(), 0.toDouble())
        invalidateCentered()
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
    fun invalidateCentered() {
        centered = false
    }

    @Extension
    fun scrollTo(x: Double, y: Double) {
        val dx = -(scrollX + x)
        val dy = -(scrollY + y)
        scrollBy(dx, dy)
    }

    @Extension
    fun clampScroll() {
        if (!centered || minX > maxX || minY > maxY) return
        val treeWidth = tab.screen.treeWidth
        val treeHeight = tab.screen.treeHeight
        scrollX = if (maxX - minX > treeWidth) {
            scrollX.coerceIn((treeWidth - maxX).toDouble(), (-minX).toDouble())
        } else {
            (treeWidth - (maxX + minX)) / 2.0
        }
        scrollY = if (maxY - minY > treeHeight) {
            scrollY.coerceIn((treeHeight - maxY).toDouble(), (-minY).toDouble())
        } else {
            (treeHeight - (maxY + minY)) / 2.0
        }
    }

    @Extension
    fun setMin(x: Int?, y: Int?) {
        x?.let { minX = it }
        y?.let { minY = it }
    }

    @Extension
    fun setMax(x: Int?, y: Int?) {
        x?.let { maxX = it }
        y?.let { maxY = it }
    }

    @Extension
    fun setScroll(x: Double?, y: Double?) {
        x?.let { scrollX = it }
        y?.let { scrollY = it }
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

    @KShadow(PRIVATE)
    abstract var scrollY: Double

    @KShadow(PRIVATE)
    abstract var minX: Int

    @KShadow(PRIVATE)
    abstract var minY: Int

    @KShadow(PRIVATE)
    abstract var maxX: Int

    @KShadow(PRIVATE)
    abstract var maxY: Int

    @KShadow(PRIVATE)
    abstract var fade: Float

    @KShadow(PRIVATE)
    abstract var centered: Boolean

    @KShadow(PRIVATE)
    abstract var hovered: AdvancementWidget?

    @MappingName("scroll")
    @KShadow(PUBLIC)
    abstract fun scrollBy(dx: Double, dy: Double)
}
