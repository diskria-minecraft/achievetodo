package io.github.diskria.achievetodo.features.advancements.search

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod
import io.github.diskria.achievetodo.Colors
import io.github.diskria.achievetodo.extensions.Op
import io.github.diskria.achievetodo.extensions.invoke
import io.github.diskria.achievetodo.features.advancements.fixes.screen
import io.github.diskria.lapis.annotations.KMixin
import io.github.diskria.lapis.annotations.Side
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.advancements.AdvancementWidget
import net.minecraft.util.FormattedCharSequence

@KMixin<AdvancementWidget>(Side.Client)
abstract class SearchHighlighter {
    @WrapMethod(method = ["extractMultilineText"])
    fun AdvancementWidget.highlightFoundSearchQuery(
        graphics: GuiGraphicsExtractor,
        lines: List<FormattedCharSequence>,
        x: Int, y: Int,
        color: Int,
        op: Op<Unit>
    ) {
        val screen = screen
        val mode = screen?.activeSearchMode
        if (mode == null || mode == AdvancementsSearchMode.CRITERIA) {
            return op(graphics, lines, x, y, color)
        }
        val query = screen.searchQuery
        val fullText = StringBuilder()
        val charMap = mutableListOf<Pair<Int, Int>?>()
        lines.forEachIndexed { lineIndex, line ->
            if (lineIndex > 0) {
                val lastChar = fullText.lastOrNull()
                if (lastChar != null && !lastChar.isWhitespace()) {
                    fullText.append(' ')
                    charMap.add(null)
                }
            }
            var codePointIndex = 0
            line.accept { _, _, codePoint ->
                val start = fullText.length
                fullText.appendCodePoint(codePoint)
                val end = fullText.length
                (start until end).forEach { _ ->
                    charMap.add(lineIndex to codePointIndex)
                }
                codePointIndex++
                true
            }
        }
        val text = fullText.toString()
        val highlightedPerLine = Array(lines.size) { mutableSetOf<Int>() }
        var searchIndex = 0
        while (searchIndex < text.length) {
            val matchStart = text.indexOf(query, searchIndex, ignoreCase = true)
            if (matchStart == -1) break
            val matchEnd = matchStart + query.length
            (matchStart until matchEnd).forEach { k ->
                val mapping = charMap.getOrNull(k)
                if (mapping != null) {
                    highlightedPerLine[mapping.first].add(mapping.second)
                }
            }
            searchIndex = matchStart + maxOf(1, query.length)
        }
        if (highlightedPerLine.all { it.isEmpty() }) {
            return op(graphics, lines, x, y, color)
        }
        val newLines = lines.mapIndexed { lineIndex, originalLine ->
            val highlighted = highlightedPerLine[lineIndex]
            if (highlighted.isEmpty()) {
                originalLine
            } else {
                FormattedCharSequence { sink ->
                    var codePointIndex = 0
                    originalLine.accept { index, style, codePoint ->
                        val finalStyle = if (codePointIndex in highlighted) {
                            style.withColor(Colors.GOLD).withUnderlined(true)
                        } else {
                            style
                        }
                        codePointIndex++
                        sink.accept(index, finalStyle, codePoint)
                    }
                }
            }
        }
        op(graphics, newLines, x, y, color)
    }
}
