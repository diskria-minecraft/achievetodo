package io.github.diskria.achievetodo.utils

import io.github.diskria.lapis.annotations.*
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.advancements.AdvancementTab
import net.minecraft.client.gui.screens.advancements.AdvancementWidget
import net.minecraft.client.gui.screens.advancements.AdvancementsScreen
import javax.lang.model.element.Modifier.FINAL
import javax.lang.model.element.Modifier.PRIVATE

@KMixin<AdvancementWidget>(Side.Client)
abstract class AdvancementWidgetExtensions {

    @Extension
    val screen: AdvancementsScreen?
        get() = tab?.screen ?: Minecraft.getInstance().gui.screen() as? AdvancementsScreen

    @Extension
    var tab: AdvancementTab? = null

    @Extension
    fun clearChildren() {
        children.clear()
    }

    @Extension
    fun resetLocation() {
        x = 0
        y = 0
    }

    @KShadow(PRIVATE, FINAL)
    abstract val children: MutableList<AdvancementWidget>

    @Extension
    val parent: AdvancementWidget? get() = parentInternal

    @MappingName("parent")
    @KShadow(PRIVATE)
    abstract val parentInternal: AdvancementWidget?

    @KShadow(PRIVATE, FINAL)
    abstract var x: Int

    @KShadow(PRIVATE, FINAL)
    abstract var y: Int
}
