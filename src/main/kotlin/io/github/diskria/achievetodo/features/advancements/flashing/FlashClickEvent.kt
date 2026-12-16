package io.github.diskria.achievetodo.features.advancements.flashing

import io.github.diskria.achievetodo.BacapLang
import io.github.diskria.achievetodo.extensions.toNbtOrNull
import io.github.diskria.achievetodo.extensions.withFooterStyle
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.CommonComponents
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import java.util.*

object FlashClickEvent {

    val CUSTOM_ID = Identifier.fromNamespaceAndPath("advancements_explorer", "action/flash_advancement")

    val clickableTip = Component.empty()
        .append(CommonComponents.NEW_LINE)
        .append("-> (").append(BacapLang.clickToView).append(")")
        .withFooterStyle()

    fun create(advancementId: Identifier): ClickEvent.Custom? =
        advancementId.toNbtOrNull(Identifier.CODEC)?.let { ClickEvent.Custom(CUSTOM_ID, Optional.of(it)) }
}
