package io.github.diskria.achievetodo.extensions

import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import net.minecraft.server.packs.repository.Pack
import net.minecraft.server.packs.repository.PackCompatibility
import net.minecraft.world.flag.FeatureFlagSet

val Minecraft.scaledMouseX get() = mouseHandler.getScaledXPos(window).toInt()
val Minecraft.scaledMouseY get() = mouseHandler.getScaledYPos(window).toInt()

fun createPackMetadata(description: Component): Pack.Metadata =
    Pack.Metadata(description, PackCompatibility.COMPATIBLE, FeatureFlagSet.of(), emptyList())

fun Int.isEven() = (this and 1) == 0
fun Int.toEven(): Int = this and 1.inv()

fun String.capitalized(): String =
    replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }

inline fun <T> List<T>.indexOfFirstOrNull(predicate: (T) -> Boolean): Int? =
    indexOfFirst(predicate).takeIf { it != -1 }
