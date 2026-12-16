package io.github.diskria.achievetodo.features.advancements.search

import com.llamalad7.mixinextras.injector.ModifyExpressionValue
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod
import io.github.diskria.achievetodo.extensions.*
import io.github.diskria.achievetodo.features.advancements.AdvancementsScreenTexture
import io.github.diskria.achievetodo.features.advancements.clicks.AdvancementClickListener
import io.github.diskria.achievetodo.features.advancements.fixes.*
import io.github.diskria.achievetodo.features.advancements.flashing.FlashingType
import io.github.diskria.achievetodo.features.advancements.flashing.startFlashing
import io.github.diskria.achievetodo.features.advancements.resize.treeWidth
import io.github.diskria.achievetodo.overrides.minecraft
import io.github.diskria.lapis.annotations.*
import net.minecraft.advancements.AdvancementNode
import net.minecraft.advancements.AdvancementType
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.GuiPipeline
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
abstract class SearchGridModeResultsHolder(@Origin private val screen: AdvancementsScreen) {

    private val virtualTabRoot by lazy {
        val holder = buildAdvancementHolder(TAB_ID) {
            rootDisplay(hidden = true)
        }
        AdvancementNode(holder, null)
    }

    private val virtualTab = requireNotNull(AdvancementTab.create(screen.minecraft, screen, 0, virtualTabRoot))
    private val searchResults = mutableListOf<AdvancementSearchCandidate>()

    private var gridColumns = 0
    private var gridHorizontalMargin = 0
    private var lastQuery = ""

    @Extension
    fun resolveGridSearchResultClickListener(tab: AdvancementTab): AdvancementClickListener? {
        if (!tab.isGridSearchResults) {
            return null
        }
        return AdvancementClickListener { clickedId ->
            if (screen.startFlashing(clickedId, FlashingType.FRAME)) {
                screen.activeSearchMode = null
                return@AdvancementClickListener true
            }
            return@AdvancementClickListener false
        }
    }

    @Extension
    fun searchInGridMode(query: String) {
        val isQueryChanged = query != lastQuery
        lastQuery = query

        searchResults.clear()
        if (query.isEmpty()) {
            virtualTab.resetContents()
            return
        }
        val trimmedQuery = query.trim()
        advancements.searchCandidates().filterTo(searchResults) { (id, _, display) ->
            id.toString() == trimmedQuery || screen.advancementTextMatches(display, query)
        }
        searchResults.sortWith(
            compareBy<AdvancementSearchCandidate> { it.progress.isDone }
                .thenByDescending { (it.progress.percent * 10).toInt() }
                .thenBy { (_, node, display) ->
                    if (node.advancement().isRoot) Int.MIN_VALUE
                    else TYPE_ORDER.indexOf(display.type).takeIf { it != -1 } ?: Int.MAX_VALUE
                }
                .thenBy { (id) -> id }
        )
        updateGrid(resetScrollY = isQueryChanged)
    }

    @WrapMethod(method = ["extractRenderState"])
    fun updateGridBounds(graphics: GuiGraphicsExtractor, op: Op<Unit>) {
        if (screen.activeSearchMode == AdvancementsSearchMode.GRID) {
            val treeWidth = screen.treeWidth
            val maxFrameSize = AdvancementsScreenTexture.Widget.FRAME_SIZE + 2
            val columnsCount = treeWidth / maxFrameSize
            val rowWidth = maxFrameSize * columnsCount
            val offsetX = (treeWidth - rowWidth - AdvancementsScreenTexture.Widget.TitleBox.CAP_WIDTH) / 2
            if (gridColumns != columnsCount || gridHorizontalMargin != offsetX) {
                gridColumns = columnsCount
                gridHorizontalMargin = offsetX
                updateGrid()
            }
            virtualTab.clampScroll()
            virtualTab.setScroll(gridHorizontalMargin.toDouble(), virtualTab.scrollY)
        }
        op(graphics)
    }

    @ModifyExpressionValue(
        method = [
            "extractRenderState",
            "extractInside",
            "extractWindow",
            "extractTooltips",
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
    fun AdvancementsScreen.showVirtualTab(original: AdvancementTab?) = when {
        activeSearchMode != AdvancementsSearchMode.GRID -> original
        searchResults.isEmpty() -> null
        else -> virtualTab
    }

    private fun updateGrid(resetScrollY: Boolean = false) {
        val prevScrollY = virtualTab.scrollY
        val prevHoveredId = virtualTab.hovered?.advancementId
        val prevFade = virtualTab.fade
        virtualTab.resetContents()
        if (searchResults.isEmpty()) return
        val targetScrollY = if (resetScrollY) AdvancementsScreenTexture.Tree.PADDING.toDouble() else prevScrollY
        virtualTab.setScroll(gridHorizontalMargin.toDouble(), targetScrollY)
        virtualTab.markCentered()
        var parentNode = virtualTabRoot
        var x = 0
        var y = 0
        searchResults.forEach { (id, node, display, progress) ->
            val originalAdvancement = node.advancement()
            val childHolder = buildAdvancementHolder(id) {
                parent(parentNode.holder())
                display(display)
                rewards(originalAdvancement.rewards)
                originalAdvancement.criteria.forEach { (name, criterion) -> addCriterion(name, criterion) }
                requirements(originalAdvancement.requirements)
            }
            val childNode = parentNode.child(childHolder) { setLocation(x.toFloat(), y.toFloat()) }
            virtualTab.addWidget(childNode) { setProgress(progress) }
            if (x == gridColumns - 1) {
                parentNode = virtualTabRoot
                x = 0
                y++
            } else {
                parentNode = childNode
                x++
            }
        }
        virtualTab.clampScroll()
        virtualTab.setScroll(gridHorizontalMargin.toDouble(), virtualTab.scrollY)
        if (prevHoveredId != null) {
            val restoredWidget = virtualTab.getWidgetFor(prevHoveredId)
            if (restoredWidget != null) {
                virtualTab.hovered = restoredWidget
                virtualTab.fade = prevFade
            }
        }
    }

    @KShadow(PRIVATE, FINAL)
    abstract val advancements: ClientAdvancements

    companion object {
        private val TYPE_ORDER = listOf(
            AdvancementType.TASK,
            AdvancementType.GOAL,
            AdvancementType.CHALLENGE,
        )
    }
}

@KMixin<AdvancementTab>(Side.Client)
abstract class SearchGridModeResultsRenderer(@Origin val tab: AdvancementTab) {

    @WrapWithCondition(
        method = ["extractContents"],
        at = [At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blit(Lnet/minecraft/client/gui/GuiPipeline;Lnet/minecraft/resources/Identifier;IIFFIIII)V"
        )]
    )
    fun hideBackground(
        graphics: GuiGraphicsExtractor,
        pipeline: GuiPipeline,
        texture: Identifier,
        x: Int, y: Int,
        u: Float, v: Float,
        width: Int, height: Int,
        textureWidth: Int, textureHeight: Int,
    ) = !tab.isGridSearchResults

    @WrapWithCondition(
        method = ["extractContents"],
        at = [At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/screens/advancements/AdvancementWidget;extractConnectivity(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIZ)V"
        )]
    )
    fun hideConnectivity(
        widget: AdvancementWidget,
        graphics: GuiGraphicsExtractor,
        treeLeft: Int, treeTop: Int,
        isBorderPass: Boolean,
    ) = !tab.isGridSearchResults
}

private val TAB_ID = Identifier.fromNamespaceAndPath("advancements_explorer-search", "grid/root")

val Identifier.isGridSearchResults get() = this == TAB_ID
val AdvancementTab.isGridSearchResults get() = id.isGridSearchResults
