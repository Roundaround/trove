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
// `core` ships genuine per-loader bootstrap (entrypoints, PathAccessor impls,
// event bridges). `config-gui` is still per-loader after TR-017 because the
// physical move from common/ → src/ + dep rewires haven't landed yet for it;
// once they do (next commit in this series) the list shrinks to just `core`.
val perLoaderModules = listOf("core", "config-gui")

// Loader-neutral modules (TR-003 + TR-017): publish one JAR each, no loader
// axis. Bytecode is identical across loaders AND deps don't pin a loader axis.
// `gui` joins TR-017 because Allay gained a manifest-free mixin-discovery
// path (allay@b05a018) — its mixin configs ship at the JAR root and Allay's
// LibraryMixinExtractor globs them without needing a loader manifest;
// @InjectedInterface bytecode annotations replace the per-loader
// interface_injections.json sidecars.
val loaderNeutralModules = listOf("common", "observables", "network", "config", "gui")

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
