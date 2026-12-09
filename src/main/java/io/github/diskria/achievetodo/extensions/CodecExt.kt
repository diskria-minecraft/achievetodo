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

fun <O : Any, F : Any> KProperty1<O, F>.withCodec(codec: Codec<F>): RecordCodecBuilder<O, F> =
    codec.fieldOf(name).forGetter(this)

@JvmName("withCodecNullable")
fun <O : Any, F : Any> KProperty1<O, F?>.withCodec(codec: Codec<F>): RecordCodecBuilder<O, Optional<F>> =
    codec.optionalFieldOf(name).forGetter { Optional.ofNullable(get(it)) }
