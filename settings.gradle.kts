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

val modules = listOf("observables", "core", "network", "gui", "config", "config-gui")
val loaders = listOf("fabric", "neoforge")

// Project paths match the published mod_id (= archivesName) per subproject
// so Gradle's variant-aware module identifier (group:name:version) is
// unique across the twelve sibling subprojects. A nested path like
// `:modules:{module}:{loader}` would give every loader subproject the leaf
// name "fabric" or "neoforge" — which collides as a module identifier and
// makes `api(project(":..."))` resolve back to whichever sibling Gradle
// registered first, surfacing as "circular dependency on compileJava".
// Directory layout is unchanged (still `modules/{module}/{loader}/`).
modules.forEach { module ->
    loaders.forEach { loader ->
        val name = "trove-$loader-$module"
        include(":$name")
        project(":$name").projectDir = file("modules/$module/$loader")
    }
}
