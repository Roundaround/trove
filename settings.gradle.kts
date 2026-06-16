// Trove repo skeleton. Composite build of (module, loader) pairs.
// `common/` directories under each module hold loader-agnostic source — they
// are NOT registered as Gradle subprojects.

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
// project-level repositories, and PREFER_SETTINGS would emit warnings about each.

rootProject.name = "trove"

// Per-loader modules: publish one JAR per Fabric / NeoForge / Forge.
// `core` stays per-loader — its bootstrap (entrypoints, PathAccessor impls,
// event bridges) IS the per-loader content. `gametest` joined the per-loader
// axis: the game-test harness now ships a real, loader-discoverable test-only
// mod (per-loader fabric.mod.json / neoforge.mods.toml / mods.toml + a thin
// loader entrypoint) so it survives Allay's Option-B uniform shaded dev/test
// runs, where the consumer + bundled Trove run RELOCATED. The loader-neutral
// runner/driver classes are shared across the three loader subprojects via the
// non-subproject `modules/gametest/common/` srcDir; only the entrypoint
// carries loader imports.
val perLoaderModules = listOf("core", "gametest")

// Loader-neutral modules: publish one JAR each, no loader
// axis. Bytecode is identical across loaders AND deps don't pin a loader axis.
val loaderNeutralModules = listOf("common", "observables", "network", "config", "gui", "config-gui", "datagen")

// Fabric, NeoForge, and Forge are all first-class v1 loader
// targets. The root build.gradle.kts BOM-constraint loops must stay in sync
// with these lists.
//
// FORGE DEFERRED for the 26.2 line: as of MC 26.2's release (2026-06-16) no
// Forge 26.2-* build exists upstream (latest is 26.1.2-64.0.9), so its game
// artifact can't be resolved. The forge subprojects stay in-tree but inert;
// re-add "forge" here AND in build.gradle.kts troveLoaders, then bump the
// modules/{core,gametest}/forge loader_version, once Forge ships 26.2.
val loaders = listOf("fabric", "neoforge")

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
