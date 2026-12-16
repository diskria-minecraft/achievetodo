package io.github.diskria.achievetodo.features.advancements.search

import com.llamalad7.mixinextras.injector.ModifyExpressionValue
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod
import io.github.diskria.achievetodo.extensions.*
import io.github.diskria.achievetodo.features.advancements.clicks.AdvancementClickListener
import io.github.diskria.achievetodo.features.advancements.fixes.forceShowTooltipBelowRight
import io.github.diskria.achievetodo.features.advancements.fixes.resetLocation
import io.github.diskria.achievetodo.features.advancements.overrides.requirementDisplays
import io.github.diskria.achievetodo.features.advancements.resize.treeBottom
import io.github.diskria.achievetodo.features.advancements.resize.treeLeft
import io.github.diskria.achievetodo.features.advancements.resize.treeRight
import io.github.diskria.achievetodo.features.advancements.resize.treeTop
import io.github.diskria.achievetodo.overrides.minecraft
import io.github.diskria.lapis.annotations.*
import net.minecraft.advancements.AdvancementNode
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.advancements.AdvancementTab
import net.minecraft.client.gui.screens.advancements.AdvancementWidget
import net.minecraft.client.gui.screens.advancements.AdvancementsScreen
import net.minecraft.client.multiplayer.ClientAdvancements
import net.minecraft.resources.Identifier
import org.objectweb.asm.Opcodes
import org.spongepowered.asm.mixin.injection.At
import javax.lang.model.element.Modifier.FINAL
import javax.lang.model.element.Modifier.PRIVATE

@KMixin<AdvancementsScreen>(Side.Client)
abstract class SearchCriteriaMode(@Origin val screen: AdvancementsScreen) {

    private var candidates = emptyList<AdvancementSearchCandidate>()
    private var selectedCandidateIndex: Int? = null

    private val searchResults = mutableListOf<AdvancementSearchCandidate>()
    private var selectedSearchResultIndex: Int? = null

    private val widgetsCache = mutableMapOf<Identifier, AdvancementWidget>()

    @Extension
    fun resolveOpenCriteriaClickListener(node: AdvancementNode): AdvancementClickListener? {
        if (!node.isProgressible || node.isAbility) {
            return null
        }
        return AdvancementClickListener { clickedId ->
            screen.clearSearchQuery()
            screen.activeSearchMode = AdvancementsSearchMode.CRITERIA
            selectedCandidateIndex = candidates.indexOfFirstOrNull { (id) -> id == clickedId } ?: 0
            return@AdvancementClickListener true
        }
    }

    @Extension
    fun searchInCriteriaMode() {
        updateCandidates()
        updateResults()
    }

    @WrapMethod(method = ["extractInside"])
    fun extractCriteriaGui(graphics: GuiGraphicsExtractor, op: Op<Unit>) {
        if (screen.activeSearchMode != AdvancementsSearchMode.CRITERIA) {
            return op(graphics)
        }
        val (entries, selectedIndex) = if (screen.searchQuery.isNotEmpty()) {
            searchResults to selectedSearchResultIndex
        } else {
            candidates to selectedCandidateIndex
        }
        if (entries.isEmpty()) return op(graphics)
        val selected = entries.getOrNull(selectedIndex ?: return) ?: return
        graphics.enableScissor(screen.treeLeft, screen.treeTop, screen.treeRight, screen.treeBottom)
        graphics.pose().pushMatrix()
        graphics.pose().translate(screen.treeLeft.toFloat(), screen.treeTop.toFloat())
        val centerWidget = getWidgetFor(selected)
        centerWidget.extractHover(graphics, 0, 0, 0.0f, screen.treeLeft, screen.treeTop, screen.width)

        graphics.pose().popMatrix()
        graphics.disableScissor()
    }

    @ModifyExpressionValue(
        method = [
            "extractRenderState",
            "extractWindow",
            "extractTooltips",
            "extractInside",
            "tick",
            "mouseScrolled",
            "mouseDragged",
        ],
        at = [At(
            value = "FIELD",
            target = "Lnet/minecraft/client/gui/screens/advancements/AdvancementsScreen;selectedTab:Lnet/minecraft/client/gui/screens/advancements/AdvancementTab;",
            opcode = Opcodes.GETFIELD
        )]
    )
    fun AdvancementsScreen.pretendTabUnselected(original: AdvancementTab?): AdvancementTab? =
        if (activeSearchMode == AdvancementsSearchMode.CRITERIA) null else original

    private fun updateCandidates() {
        widgetsCache.clear()
        val idToRestore = selectedCandidateIndex?.let { candidates.getOrNull(it) }?.id
        candidates = advancements.searchCandidates().filter { it.node.isProgressible }.toList()
        selectedCandidateIndex = when {
            candidates.isEmpty() -> null
            idToRestore != null -> candidates.indexOfFirstOrNull { (id) -> id == idToRestore } ?: 0
            else -> 0
        }
    }

    private fun updateResults() {
        val idToRestore = selectedSearchResultIndex?.let { searchResults.getOrNull(it) }?.id
        searchResults.clear()
        val query = screen.searchQuery
        if (query.isEmpty()) {
            selectedSearchResultIndex = null
            return
        }
        candidates.filterTo(searchResults) { (_, node) ->
            node.requirementDisplays.any { display -> screen.requirementTextMatches(display, query) }
        }
        selectedSearchResultIndex = when {
            searchResults.isEmpty() -> null
            idToRestore != null -> searchResults.indexOfFirstOrNull { (id) -> id == idToRestore } ?: 0
            else -> 0
        }
    }

    private fun getWidgetFor(entry: AdvancementSearchCandidate) = widgetsCache.getOrPut(entry.id) {
        requireNotNull(AdvancementWidget.createWidget(screen.minecraft, entry.node)).apply {
            setProgress(entry.progress)
            resetLocation()
            forceShowTooltipBelowRight = true
        }
    }

    @KShadow(PRIVATE, FINAL)
    abstract val advancements: ClientAdvancements

    @KShadow(PRIVATE)
    abstract val selectedTab: AdvancementTab?
}
