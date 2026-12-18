package io.github.diskria.achievetodo.features.advancements.flashing

import io.github.diskria.achievetodo.BacapLang
import io.github.diskria.achievetodo.extensions.decodeOrNull
import io.github.diskria.achievetodo.extensions.toNbtOrNull
import io.github.diskria.achievetodo.extensions.withFooterStyle
import io.github.diskria.achievetodo.extensions.wrapInParentheses
import net.minecraft.network.chat.*
import net.minecraft.network.chat.contents.NbtContents
import net.minecraft.network.chat.contents.ObjectContents
import net.minecraft.network.chat.contents.SelectorContents
import net.minecraft.network.chat.contents.TranslatableContents
import net.minecraft.resources.Identifier
import java.util.*
import kotlin.jvm.optionals.getOrNull

object FlashAdvancementClickEvent {

    private val CUSTOM_ID = Identifier.fromNamespaceAndPath("advancements_explorer", "action/flash_advancement")

    fun create(id: Identifier): ClickEvent.Custom? =
        id.toNbtOrNull(Identifier.CODEC)?.let { ClickEvent.Custom(CUSTOM_ID, Optional.of(it)) }

    fun parse(event: ClickEvent.Custom): Identifier? =
        if (event.id == CUSTOM_ID) event.payload.getOrNull()?.decodeOrNull(Identifier.CODEC) else null
}

fun Component.withAdvancementLink(id: Identifier, tooltipText: Component): Component =
    copy().withStyle {
        it.withHoverEvent(HoverEvent.ShowText(tooltipText.copy().append(CLICK_TO_VIEW_FOOTER)))
            .withClickEvent(FlashAdvancementClickEvent.create(id))
    }

fun Component.withAdvancementClickAction(id: Identifier): Component {
    val result = MutableComponent.create(contents.withAdvancementClickAction(id)).setStyle(style)
    siblings.forEach { result.append(it.withAdvancementClickAction(id)) }
    val tooltipText = (result.style.hoverEvent as? HoverEvent.ShowText)?.value
    return if (result.style.clickEvent == null && tooltipText != null) {
        result.withAdvancementLink(id, tooltipText)
    } else {
        result
    }
}

private fun ComponentContents.withAdvancementClickAction(id: Identifier) = when (this) {
    is TranslatableContents -> {
        val args = args.map { if (it is Component) it.withAdvancementClickAction(id) else it }.toTypedArray()
        TranslatableContents(key, fallback, args)
    }

    is SelectorContents -> {
        val separator = separator.map { it.withAdvancementClickAction(id) }
        SelectorContents(selector, separator)
    }

    is NbtContents -> {
        val separator = separator.map { it.withAdvancementClickAction(id) }
        NbtContents(nbtPath, interpreting, plain, separator, dataSource)
    }

    is ObjectContents -> {
        val fallback = fallback.map { it.withAdvancementClickAction(id) }
        ObjectContents(contents, fallback)
    }

    else -> this
}

private val CLICK_TO_VIEW_FOOTER = Component.empty()
    .append(CommonComponents.NEW_LINE)
    .append("->").append(CommonComponents.SPACE).append(BacapLang.clickToView.wrapInParentheses())
    .withFooterStyle()
