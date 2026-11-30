package io.github.diskria.achievetodo.extensions

import com.mojang.serialization.Codec
import com.mojang.serialization.codecs.RecordCodecBuilder
import net.minecraft.nbt.NbtOps
import net.minecraft.nbt.Tag
import java.util.*
import kotlin.jvm.optionals.getOrNull
import kotlin.reflect.KProperty1

fun <T : Any> T.toNbtOrNull(codec: Codec<T>): Tag? =
    codec.encodeStart(NbtOps.INSTANCE, this).result().getOrNull()

fun <T : Any> Tag.decodeOrNull(codec: Codec<T>): T? =
    codec.parse(NbtOps.INSTANCE, this).result().getOrNull()

fun <O, A : Any> KProperty1<O, A>.withCodec(codec: Codec<A>): RecordCodecBuilder<O, A> =
    codec.fieldOf(name).forGetter(this)

@JvmName("withOptionalCodec")
fun <O, A : Any> KProperty1<O, A?>.withCodec(codec: Codec<A>): RecordCodecBuilder<O, A?> =
    codec.optionalFieldOf(name).xmap(Optional<A>::getOrNull, Optional<A>::ofNullable).forGetter(this)
