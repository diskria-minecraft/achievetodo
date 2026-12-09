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
val mixinDebug = false
loom {
    runs {
        getByName("client") {
            jvmArguments.addAll(
                "-Xms8G", "-Xmx8G",
                "-XX:+UseZGC",
                "-XX:+PerfDisableSharedMem",
                "-XX:+AlwaysPreTouch",

                "--enable-native-access=ALL-UNNAMED",
            )
            systemProperties.putAll(
                mapOf(
                    "MC_DEBUG_ENABLED" to "true",
                )
            )
            if (mixinDebug) {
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
    if (mixinDebug) {
        // Decompiler for exporting mixins as .java files
        runtimeOnly("net.fabricmc:fabric-fernflower:2.0.0")
    }

    // Performance & Quality
    runtimeOnly("maven.modrinth:better-render-distance:d4j5QWHV")                    // https://modrinth.com/mod/better-render-distance/versions?g=26.4&l=fabric
    runtimeOnly("maven.modrinth:sodium:mc26.4-0.9.4-fabric")                         // https://modrinth.com/mod/sodium/versions?g=26.4&l=fabric
    runtimeOnly("maven.modrinth:sodium-extra:mc26.4-0.9.9+fabric")                   // https://modrinth.com/mod/sodium-extra/versions?g=26.4&l=fabric
    runtimeOnly("maven.modrinth:reeses-sodium-options:mc26.4-2.2.9+fabric")          // https://modrinth.com/mod/reeses-sodium-options/versions?g=26.4&l=fabric
    runtimeOnly("maven.modrinth:c2me-fabric:0.4.2-alpha.0.159+26.4")                 // https://modrinth.com/mod/c2me-fabric/versions?g=26.4&l=fabric
    // runtimeOnly("maven.modrinth:zfastnoise:1.1.3+26.3")                           // https://modrinth.com/mod/zfastnoise/versions?g=26.4&l=fabric
    runtimeOnly("maven.modrinth:alternate-current:mc26.4-1.9.0")                     // https://modrinth.com/mod/alternate-current/versions?g=26.4&l=fabric
    runtimeOnly("maven.modrinth:lithium:mc26.4-0.27.0-fabric")                       // https://modrinth.com/mod/lithium/versions?g=26.4&l=fabric
    // runtimeOnly("maven.modrinth:async:0.2.6-hotfix+alpha-26.3")                   // https://modrinth.com/mod/async/versions?g=26.4&l=fabric
    // runtimeOnly("maven.modrinth:krypton:0.3.2")                                   // https://modrinth.com/mod/krypton/versions?g=26.4&l=fabric
    // runtimeOnly("maven.modrinth:ferrite-core:9.0.0-fabric")                       // https://modrinth.com/mod/ferrite-core/versions?g=26.4&l=fabric

    // Vanilla+ Features
    // runtimeOnly("maven.modrinth:betterf3:20.0.0")                                 // https://modrinth.com/mod/betterf3/versions?g=26.4&l=fabric
    runtimeOnly("maven.modrinth:zoomify:2.17.2+mc26.4")                              // https://modrinth.com/mod/zoomify/versions?g=26.4&l=fabric
    // runtimeOnly("maven.modrinth:language-reload:1.7.8+26.3")                      // https://modrinth.com/mod/language-reload/versions?g=26.4&l=fabric
    runtimeOnly("maven.modrinth:third-person-nametags:1.9.0")                        // https://modrinth.com/mod/third-person-nametags/versions?g=26.4&l=fabric
    // runtimeOnly("maven.modrinth:particle-interactions:0.10.5+26.3-fabric")        // https://modrinth.com/mod/particle-interactions/versions?g=26.4&l=fabric
    runtimeOnly("maven.modrinth:shut-up-dead-entities:3Nlhervo")                     // https://modrinth.com/mod/shut-up-dead-entities/versions?g=26.4&l=fabric

    // BetterF3
    runtimeOnly("maven.modrinth:cloth-config:26.4.162+fabric")                       // https://modrinth.com/mod/cloth-config/versions?g=26.4&l=fabric
    // Zoomify
    runtimeOnly("maven.modrinth:yacl:3.9.12+26.4-fabric")                            // https://modrinth.com/mod/yacl/versions?g=26.4&l=fabric
    // Fast Noise
    // runtimeOnly("maven.modrinth:zconfig:1.0.0+26.x")                              // https://modrinth.com/mod/zconfig/versions?g=26.4&l=fabric

    // Menu
    runtimeOnly("maven.modrinth:modmenu:22.0.0-rc.1")                                // https://modrinth.com/mod/modmenu/versions?g=26.4&l=fabric
}
