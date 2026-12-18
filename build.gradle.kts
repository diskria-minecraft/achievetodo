import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.fabric.loom)
    alias(libs.plugins.lapis)
}

val namespace = "io.github.diskria"
val modId = "achievetodo"
val modPackage = "$namespace.$modId"

group = namespace
version = "3.0.0"

loom {
    accessWidenerPath = file("src/main/resources/$modId.classtweaker")
}

fabricApi {
    configureDataGeneration {
        client = true
    }
}

lapis {
    uniqueModPrefix = "$modId$"
    mixinConfig = file("src/main/resources/$modId.mixins.json")
}

dependencies {
    minecraft(libs.minecraft)

    implementation(libs.fabric.loader)
    implementation(libs.fabric.kotlin)
    implementation(libs.fabric.api)
}

tasks.withType<Jar> {
    exclude("**/*.kotlin_module")
}

tasks.withType<JavaCompile>().configureEach {
    options.release = 25
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_25
        freeCompilerArgs.addAll("-Xjsr305=strict")
    }
}

java {
    sourceCompatibility = JavaVersion.VERSION_25
    targetCompatibility = JavaVersion.VERSION_25
}

repositories {
    mavenLocal()
    mavenCentral()
    exclusiveContent {
        forRepository {
            maven("https://api.modrinth.com/maven") { name = "Modrinth" }
        }
        filter {
            includeGroup("maven.modrinth")
        }
    }
}

// Local Dev Env
val debugMode = false
loom {
    runs {
        getByName("client") {
            jvmArguments.addAll(
                "-Xms8G", "-Xmx8G",
                "-XX:+UseZGC",
                "-XX:+UseCompactObjectHeaders",
                "-XX:+PerfDisableSharedMem",
                "-XX:+AlwaysPreTouch",

                "--enable-native-access=ALL-UNNAMED",
            )
            if (debugMode) {
                systemProperties.putAll(
                    mapOf(
                        "MC_DEBUG_ENABLED" to "true",
                    )
                )
                systemProperties.putAll(
                    mapOf(
                        "mixin.debug.export" to "true",
                        "mixin.debug.verify" to "true",
                        "mixin.dumpTargetOnFailure" to "true",
                        "mixin.checks.interfaces" to "true",
                    )
                )
            }

            val isLinux = System.getProperty("os.name").lowercase().contains("linux")
            val isWayland = System.getenv("XDG_SESSION_TYPE").equals("wayland", ignoreCase = true) ||
                    !System.getenv("WAYLAND_DISPLAY").isNullOrBlank()

            if (isLinux && isWayland) {
                val envMap = mutableMapOf<String, Any>(
                    "SDL_VIDEODRIVER" to "wayland",
                    "SDL_WL_CURSOR_WARP" to 0,
                )
                val isX64 = System.getProperty("os.arch").lowercase() in listOf("amd64", "x86_64")
                val nvidiaEgl = "/usr/share/glvnd/egl_vendor.d/10_nvidia.json"
                val hasNvidia = File("/proc/driver/nvidia/version").isFile && File(nvidiaEgl).isFile
                if (isX64 && hasNvidia) {
                    val nvidiaFixes = mapOf(
                        "__EGL_VENDOR_LIBRARY_FILENAMES" to nvidiaEgl,
                        "__GL_THREADED_OPTIMIZATIONS" to 0,
                        "__GLX_VENDOR_LIBRARY_NAME" to "nvidia",
                        "EGL_PLATFORM" to "wayland",
                        "GBM_BACKEND" to "nvidia-drm",
                        "MESA_LOADER_DRIVER_OVERRIDE" to "zink",
                    )
                    nvidiaFixes.forEach { (key, value) ->
                        if (System.getenv(key) == null) {
                            envMap[key] = value
                        }
                    }
                }
                environmentVars.putAll(envMap)
            }
        }
    }
    runs.all {
        runDirectory = layout.projectDirectory.dir("run/$name")
    }
}

dependencies {
    if (debugMode) {
        // Decompiler for exporting mixins as .java files
        runtimeOnly("net.fabricmc:fabric-fernflower:2.0.0")
    }

    // Libraries & APIs
    runtimeOnly("maven.modrinth:cloth-config:26.4.173+fabric")                           // https://modrinth.com/mod/cloth-config/versions?g=26.4.1&g=26.4&l=fabric
    runtimeOnly("maven.modrinth:yacl:3.9.12+26.4-fabric")                                // https://modrinth.com/mod/yacl/versions?g=26.4.1&g=26.4&l=fabric
    runtimeOnly("maven.modrinth:architectury-api:23.2.3+fabric")                         // https://modrinth.com/mod/architectury-api/versions?g=26.4.1&g=26.4&l=fabric
    runtimeOnly("maven.modrinth:mru:1.0.46+26.4-fabric")                                 // https://modrinth.com/mod/mru/versions?g=26.4.1&g=26.4&l=fabric
    runtimeOnly("maven.modrinth:tcdcommons:5.11.0+fn-26.4-rev.1")                        // https://modrinth.com/mod/tcdcommons/versions?g=26.4.1&g=26.4&l=fabric
    runtimeOnly("maven.modrinth:libjf:26.4.1")                                           // https://modrinth.com/mod/libjf/versions?g=26.4.1&g=26.4&l=fabric
    // runtimeOnly("maven.modrinth:zconfig:1.0.0+26.x")                                  // https://modrinth.com/mod/zconfig/versions?g=26.4.1&g=26.4&l=fabric

    // Utilities
    runtimeOnly("maven.modrinth:respackopts:26.4.0")                                     // https://modrinth.com/mod/respackopts/versions?g=26.4.1&g=26.4&l=fabric

    // Performance & Quality
    runtimeOnly("maven.modrinth:sodium:mc26.4-0.9.4-fabric")                             // https://modrinth.com/mod/sodium/versions?g=26.4.1&g=26.4&l=fabric
    runtimeOnly("maven.modrinth:sodium-extra:mc26.4.1-0.9.10+fabric")                    // https://modrinth.com/mod/sodium-extra/versions?g=26.4.1&g=26.4&l=fabric
    runtimeOnly("maven.modrinth:reeses-sodium-options:mc26.4-2.2.9+fabric")              // https://modrinth.com/mod/reeses-sodium-options/versions?g=26.4.1&g=26.4&l=fabric
    runtimeOnly("maven.modrinth:iris:1.12.5+26.4.1-fabric")                              // https://modrinth.com/mod/iris/versions?g=26.4.1&g=26.4&l=fabric
    runtimeOnly("maven.modrinth:alternate-current:mc26.4-1.9.0")                         // https://modrinth.com/mod/alternate-current/versions?g=26.4.1&g=26.4&l=fabric
    runtimeOnly("maven.modrinth:lithium:mc26.4-0.27.1-fabric")                           // https://modrinth.com/mod/lithium/versions?g=26.4.1&g=26.4&l=fabric
    runtimeOnly("maven.modrinth:krypton:0.3.3")                                          // https://modrinth.com/mod/krypton/versions?g=26.4.1&g=26.4&l=fabric
    runtimeOnly("maven.modrinth:async-pack-scan:26.4.0")                                 // https://modrinth.com/mod/async-pack-scan/versions?g=26.4.1&g=26.4&l=fabric
    runtimeOnly("maven.modrinth:ferrite-core:9.0.0-fabric")                              // https://modrinth.com/mod/ferrite-core/versions?g=26.4.1&g=26.4&l=fabric
    runtimeOnly("maven.modrinth:modernfix-mvus:5.27.21-build.3")                         // https://modrinth.com/mod/modernfix-mvus/versions?g=26.4.1&g=26.4&l=fabric
    runtimeOnly("maven.modrinth:better-render-distance:d4j5QWHV")                        // https://modrinth.com/mod/better-render-distance/versions?g=26.4.1&g=26.4&l=fabric
    runtimeOnly("maven.modrinth:c2me-fabric:0.4.2-alpha.0.170+26.4.1")                   // https://modrinth.com/mod/c2me-fabric/versions?g=26.4.1&g=26.4&l=fabric
    runtimeOnly("maven.modrinth:scalablelux:0.3.0-alpha.0.11+26.4.1")                    // https://modrinth.com/mod/scalablelux/versions?g=26.4.1&g=26.4&l=fabric
    runtimeOnly("maven.modrinth:bobby:5.2.18+mc26.4")                                    // https://modrinth.com/mod/bobby/versions?g=26.4.1&g=26.4&l=fabric
    runtimeOnly("maven.modrinth:vmp-fabric:0.2.0+beta.7.239+26.4")                       // https://modrinth.com/mod/vmp-fabric/versions?g=26.4.1&g=26.4&l=fabric
    runtimeOnly("maven.modrinth:controlify:4.1.0+mc26.4")                                // https://modrinth.com/mod/controlify/versions?g=26.4.1&g=26.4&l=fabric
    runtimeOnly("maven.modrinth:dynamic-fps:OmooUgIq")                                   // https://modrinth.com/mod/dynamic-fps/versions?g=26.4.1&g=26.4&l=fabric
    runtimeOnly("maven.modrinth:immediatelyfast:1.18.0+26.4-fabric")                     // https://modrinth.com/mod/immediatelyfast/versions?g=26.4.1&g=26.4&l=fabric
    runtimeOnly("maven.modrinth:ixeris:4.7.1+26.4-fabric")                               // https://modrinth.com/mod/ixeris/versions?g=26.4.1&g=26.4&l=fabric
    runtimeOnly("maven.modrinth:entityculling:kPeEL9g4")                                 // https://modrinth.com/mod/entityculling/versions?g=26.4.1&g=26.4&l=fabric
    runtimeOnly("maven.modrinth:moreculling:1.10.0-beta.1")                              // https://modrinth.com/mod/moreculling/versions?g=26.4.1&g=26.4&l=fabric
    // runtimeOnly("maven.modrinth:zfastnoise:1.1.3+26.3")                               // https://modrinth.com/mod/zfastnoise/versions?g=26.4.1&g=26.4&l=fabric

    // Vanilla+
    runtimeOnly("maven.modrinth:no-resource-pack-warnings:1.5.0")                        // https://modrinth.com/mod/no-resource-pack-warnings/versions?g=26.4.1&g=26.4&l=fabric
    runtimeOnly("maven.modrinth:yeetus-experimentus:fjytfx6Z")                           // https://modrinth.com/mod/yeetus-experimentus/versions?g=26.4.1&g=26.4&l=fabric
    runtimeOnly("maven.modrinth:shut-up-dead-entities:3Nlhervo")                         // https://modrinth.com/mod/shut-up-dead-entities/versions?g=26.4.1&g=26.4&l=fabric
    runtimeOnly("maven.modrinth:zoomify:2.17.2+mc26.4")                                  // https://modrinth.com/mod/zoomify/versions?g=26.4.1&g=26.4&l=fabric
    runtimeOnly("maven.modrinth:third-person-nametags:1.9.0")                            // https://modrinth.com/mod/third-person-nametags/versions?g=26.4.1&g=26.4&l=fabric
    runtimeOnly("maven.modrinth:particle-rain:v4.0.5+26.4-fabric")                       // https://modrinth.com/mod/particle-rain/versions?g=26.4.1&g=26.4&l=fabric
    runtimeOnly("maven.modrinth:adaptive-tooltips:1.4.3+26.4")                           // https://modrinth.com/mod/adaptive-tooltips/versions?g=26.4.1&g=26.4&l=fabric
    runtimeOnly("maven.modrinth:lambdynamiclights:4.14.1+26.4")                          // https://modrinth.com/mod/lambdynamiclights/versions?g=26.4.1&g=26.4&l=fabric
    runtimeOnly("maven.modrinth:xaeros-world-map:fabric-26.4-1.47.5")                    // https://modrinth.com/mod/xaeros-world-map/versions?g=26.4.1&g=26.4&l=fabric
    runtimeOnly("maven.modrinth:monsters-in-the-closet-reborn:as174yjl")                 // https://modrinth.com/mod/monsters-in-the-closet-reborn/versions?g=26.4.1&g=26.4&l=fabric
    runtimeOnly("maven.modrinth:not-enough-animations:I7yBq24r")                         // https://modrinth.com/mod/not-enough-animations/versions?g=26.4.1&g=26.4&l=fabric
    runtimeOnly("maven.modrinth:entitytexturefeatures:7.2.10-fabric-26.4")               // https://modrinth.com/mod/entitytexturefeatures/versions?g=26.4.1&g=26.4&l=fabric
    runtimeOnly("maven.modrinth:entity-model-features:3.3.16-fabric-26.4")               // https://modrinth.com/mod/entity-model-features/versions?g=26.4.1&g=26.4&l=fabric
    runtimeOnly("maven.modrinth:3dskinlayers:FkP6Rsat")                                  // https://modrinth.com/mod/3dskinlayers/versions?g=26.4.1&g=26.4&l=fabric
    runtimeOnly("maven.modrinth:shulkerboxtooltip:5.4.4+26.4-fabric")                    // https://modrinth.com/mod/shulkerboxtooltip/versions?g=26.4.1&g=26.4&l=fabric
    runtimeOnly("maven.modrinth:better-mount-hud:1.3.1")                                 // https://modrinth.com/mod/better-mount-hud/versions?g=26.4.1&g=26.4&l=fabric
    runtimeOnly("maven.modrinth:chatanimation:1.3.6+fabric-26.4")                        // https://modrinth.com/mod/chatanimation/versions?g=26.4.1&g=26.4&l=fabric
    runtimeOnly("maven.modrinth:better-stats:5.11.0+fn-26.4-rev.1")                      // https://modrinth.com/mod/better-stats/versions?g=26.4.1&g=26.4&l=fabric
    runtimeOnly("maven.modrinth:sound:2.7.0+26.4-fabric")                                // https://modrinth.com/mod/sound/versions?g=26.4.1&g=26.4&l=fabric
    runtimeOnly("maven.modrinth:smooth-scroll:3.1.2")                                    // https://modrinth.com/mod/smooth-scroll/versions?g=26.4.1&g=26.4&l=fabric
    // runtimeOnly("maven.modrinth:language-reload:1.7.8+26.3")                          // https://modrinth.com/mod/language-reload/versions?g=26.4.1&g=26.4&l=fabric
    // runtimeOnly("maven.modrinth:particle-interactions:0.10.5+26.3-fabric")            // https://modrinth.com/mod/particle-interactions/versions?g=26.4.1&g=26.4&l=fabric

    // Branding & Menu
    runtimeOnly("maven.modrinth:main-menu-credits:1.4.1+26.4")                           // https://modrinth.com/mod/main-menu-credits/versions?g=26.4.1&g=26.4&l=fabric
    runtimeOnly("maven.modrinth:modmenu:22.0.0-rc.2")                                    // https://modrinth.com/mod/modmenu/versions?g=26.4.1&g=26.4&l=fabric
}

//// Resource Packs
// GUI & i18n
// https://modrinth.com/resourcepack/default-dark-mode/versions
// https://modrinth.com/resourcepack/fresh-hearts/versions
// https://modrinth.com/resourcepack/translations-for-sodium/versions
// https://modrinth.com/resourcepack/bacap-language-pack/versions
// Vanilla+
// https://modrinth.com/resourcepack/painting-variant-sprites/versions
// https://modrinth.com/resourcepack/unique-potions/versions
// https://modrinth.com/resourcepack/enchanted-books-re-covered/versions
// https://modrinth.com/resourcepack/visual-goat-horns/versions
// https://modrinth.com/resourcepack/buckets-lishhhhmm/versions (noAn)
// https://modrinth.com/resourcepack/shureees-block-icons/versions
// https://modrinth.com/resourcepack/shureees-note-blocks/versions
// https://modrinth.com/resourcepack/re-festive-chests/versions
// https://modrinth.com/resourcepack/theones-eating-animation-pack/versions
// https://modrinth.com/resourcepack/chiseled-stone-brick-fix/versions

//// Shader Packs
// https://modrinth.com/shader/i-like-vanilla/versions
