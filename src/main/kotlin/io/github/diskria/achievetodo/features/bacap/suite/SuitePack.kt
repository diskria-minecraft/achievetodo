package io.github.diskria.achievetodo.features.bacap.suite

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod
import io.github.diskria.achievetodo.AchieveToDoMod
import io.github.diskria.achievetodo.ModLang
import io.github.diskria.achievetodo.VanillaLang
import io.github.diskria.achievetodo.config.ModServerConfig
import io.github.diskria.achievetodo.extensions.*
import io.github.diskria.lapis.annotations.KMixin
import io.github.diskria.lapis.annotations.Side
import net.fabricmc.fabric.api.resource.v1.ResourceLoader
import net.fabricmc.fabric.api.resource.v1.pack.PackActivationType
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.CommonComponents
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.ComponentUtils
import net.minecraft.network.chat.MutableComponent
import net.minecraft.server.packs.PackLocationInfo
import net.minecraft.server.packs.PackResources
import net.minecraft.server.packs.PackType
import net.minecraft.server.packs.metadata.pack.PackFormat
import net.minecraft.server.packs.repository.Pack
import kotlin.io.path.div
import kotlin.jvm.optionals.getOrNull

object SuitePack {

    const val NAME = "suite"
    const val PATH = ".${AchieveToDoMod.ID}/$NAME"

    val id = AchieveToDoMod.getIdentifier(NAME)
    val coloredName = AchieveToDoMod.COLORED_NAME.append(CommonComponents.space()).append(NAME.capitalized())
    val dir by lazy { FabricLoader.getInstance().gameDir / PATH }

    fun init() {
        val modContainer = FabricLoader.getInstance().getModContainer(AchieveToDoMod.ID).getOrNull() ?: return
        ResourceLoader.registerBuiltinPack(id, modContainer, coloredName, PackActivationType.ALWAYS_ENABLED)
    }

    fun buildDescription(): MutableComponent {
        val supportedList = buildList {
            add(VanillaLang.hardcoreGameMode.withStyle(BacCorePack.HARDCORE.color))
            addAll(BacCompatiblePack.ALL.map { Component.literal(it.main.name).withStyle(it.main.color) })
        }
        return ModLang.formatSuitePackDescription(
            ComponentUtils.formatList(supportedList, ComponentUtils.DEFAULT_NO_STYLE_SEPARATOR)
        )
    }

    fun checkPack(packId: String): Boolean = packId == id.toString()

    fun getRequiredComponents(config: ModServerConfig, isHardcore: Boolean) = when {
        !config.modEnabled -> emptyList()
        else -> mutableListOf(BacCorePack.MAIN).apply {
            if (isHardcore) add(BacCorePack.HARDCORE)
            if (config.terralithEnabled) {
                add(BacCompatiblePack.TERRALITH.main)
            }
            if (config.amplifiedNetherEnabled) {
                add(BacCompatiblePack.AMPLIFIED_NETHER.main)
            }
            if (config.nullscapeEnabled) {
                add(BacCompatiblePack.NULLSCAPE.main)
            }
        }
    }

    fun filterMissingComponents(components: List<SuiteComponent>): List<SuiteComponent> =
        components.filter { it.path.calcSha256OrNull() != it.download.sha256 }

    fun isInstalled(components: List<SuiteComponent>): Boolean =
        filterMissingComponents(components).isEmpty()

    fun validateInstalled(
        minecraft: Minecraft,
        components: List<SuiteComponent>,
        onDone: () -> Unit,
        onCancel: () -> Unit
    ): Boolean {
        if (isInstalled(components)) {
            return true
        }
        SuiteInstallers.openScreen(minecraft, components) { result ->
            if (result) onDone()
            else onCancel()
        }
        return false
    }

    fun unwrapResources(resources: List<PackResources>, components: List<SuiteComponent>): List<PackResources> {
        if (components.isEmpty()) return resources
        val suitePackIndex = resources.indexOfFirstOrNull { checkPack(it.packId()) } ?: return resources
        val missingComponents = filterMissingComponents(components)
        if (missingComponents.isNotEmpty()) {
            error("Missing or corrupted required data packs: ${missingComponents.joinToString { it.fileName }}")
        }
        val componentPackResources = components.flatMap { it.installedPack()?.open()?.toList() ?: emptyList() }
        return resources.toMutableList().apply { addAll(suitePackIndex + 1, componentPackResources) }
    }
}

@KMixin<Pack>(Side.Common)
abstract class SuitePackCustomizer {
    companion object {
        @WrapMethod(method = [$$"readPackMetadata(Lnet/minecraft/server/packs/PackLocationInfo;Lnet/minecraft/server/packs/repository/Pack$ResourcesSupplier;Lnet/minecraft/server/packs/metadata/pack/PackFormat;Lnet/minecraft/server/packs/PackType;)Lnet/minecraft/server/packs/repository/Pack$Metadata;"])
        fun overrideMetadata(
            location: PackLocationInfo,
            resources: Pack.ResourcesSupplier,
            currentPackVersion: PackFormat,
            type: PackType,
            op: Op<Pack.Metadata>
        ): Pack.Metadata? =
            if (SuitePack.checkPack(location.id)) {
                createPackMetadata(SuitePack.buildDescription())
            } else {
                runCatching { op(location, resources, currentPackVersion, type) }.getOrNull()
            }
    }
}
