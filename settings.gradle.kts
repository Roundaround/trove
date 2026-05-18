// Trove repo skeleton (SPEC §3.1). Composite build of (module, loader) pairs.
// `common/` directories under each module hold loader-agnostic source — they
// are NOT registered as Gradle subprojects (SPEC §3.1).

pluginManagement {
    repositories {
        // Local Maven first so an in-development Allay plugin overrides the release.
        mavenLocal()
        // Roundaround Maven hosts published Allay artifacts.
        maven {
            name = "RoundaroundMaven"
            url = uri("https://maven.rnda.dev/releases/")
        }
        gradlePluginPortal()
    }
    plugins {
        id("me.roundaround.allay") version "0.1.0-SNAPSHOT"
    }
}

// Note: NOT setting RepositoriesMode.PREFER_SETTINGS — Allay registers
// project-level repositories per Allay SPEC §5.2, and PREFER_SETTINGS would
// emit warnings about each.

rootProject.name = "trove"

// Per-loader modules (TR-003): publish one JAR per Fabric / NeoForge / Forge.
// `core`, `gui`, `config-gui` ship genuinely loader-specific content and stay
// per-loader permanently. `observables`, `network`, `config` are also still
// listed here but are scheduled to collapse to loader-neutral subprojects in
// follow-on TR-003 commits (their bytecode is identical across loaders);
// they move from this list to `loaderNeutralModules` below as the physical
// directory restructure lands.
val perLoaderModules = listOf("core", "observables", "network", "gui", "config", "config-gui")

// Loader-neutral modules (TR-003): publish one JAR each, no loader axis.
val loaderNeutralModules = listOf("common")

// Trove SPEC §1.1: Fabric, NeoForge, and Forge are all first-class v1 loader
// targets. The root build.gradle.kts BOM-constraint loops must stay in sync
// with these lists.
val loaders = listOf("fabric", "neoforge", "forge")

// Project paths match the published mod_id (= archivesName) per subproject so
// Gradle's variant-aware module identifier (group:name:version) is unique
// across siblings. A nested path like `:modules:{module}:{loader}` would
// give every loader subproject the leaf name "fabric"/"neoforge"/"forge" —
// which collides as a module identifier and makes `api(project(":..."))`
// resolve back to whichever sibling Gradle registered first, surfacing as
// "circular dependency on compileJava". Directory layout for per-loader is
// `modules/{module}/{loader}/`; for loader-neutral it's `modules/{module}/`.
perLoaderModules.forEach { module ->
    loaders.forEach { loader ->
        val name = "trove-$loader-$module"
        include(":$name")
        project(":$name").projectDir = file("modules/$module/$loader")
    }
}
loaderNeutralModules.forEach { module ->
    val name = "trove-$module"
    include(":$name")
    project(":$name").projectDir = file("modules/$module")
}
