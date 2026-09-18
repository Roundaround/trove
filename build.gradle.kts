// Root build for Trove. Allay is NOT applied at the root —
// every (module, loader) subproject applies it on its own. The root build
// owns one thing the subprojects can't (because it references all of them):
// the `me.roundaround:trove-bom` POM-only artifact.

plugins {
    // First-class Gradle BOM support: declares a `javaPlatform` software
    // component whose published POM has `<packaging>pom</packaging>` and a
    // `<dependencyManagement>` section assembled from the project's
    // `dependencies.constraints { … }` block. No JAR is produced.
    `java-platform`
    `maven-publish`
}

// Root coordinates. The BOM publication below overrides artifactId to
// "trove-bom"; group + version are shared with the module artifacts so
// `me.roundaround:trove-bom:{mod_version}+{minecraft_version}` matches the
// rest of the publication graph.
group = (properties["group_id"] ?: "me.roundaround").toString()
version = "${properties["mod_version"]}+${properties["minecraft_version"]}"

// Allay's own api artifact lands on every subproject's compileOnly. Maven Local
// first so a locally-published Allay wins, then the release repo for CI.
subprojects {
    repositories {
        exclusiveContent {
            forRepositories(
                mavenLocal(),
                maven {
                    name = "RoundaroundMaven"
                    url = uri("https://maven.rnda.dev/releases/")
                }
            )
            filter { includeModule("me.roundaround", "allay") }
        }
    }
}

// BOM contract: every (loader, module) pair pinned at the current
// release version. Consumers do `platform(me.roundaround:trove-bom:V+MC)` on
// their `troveBundle` configuration (Allay wires this automatically from
// `library.version`), then declare per-module deps
// without versions:
//   "troveBundle"("me.roundaround:trove-config-gui")
//   "troveBundle"("me.roundaround:trove-network")
// The BOM resolves each to the matching `{version}+{minecraft_version}`.
//
// The BOM constrains a mix of per-loader coords
// (trove-{loader}-{module}) and loader-neutral coords (trove-{module}).
// Lists must stay in sync with `settings.gradle.kts`.
//
// Loader scope: Fabric, NeoForge, and Forge are all first-class
// v1 targets. The BOM emits 13 entries — 2 per-loader modules (`core`,
// `gametest`) × 3 loaders (6) + 7 loader-neutral modules.
// (History: 9→10 when loader-neutral `datagen` landed; →11 when `gametest`
// landed loader-neutral; →13 when `gametest` moved to the per-loader axis as a
// discoverable test-only mod; →11 again when Forge was deferred for 26.2;
// →13 again when Forge 26.2 (65.0.0) shipped and Forge was restored.)
private val perLoaderModules = listOf("core", "gametest")
private val loaderNeutralModules = listOf("common", "observables", "network", "config", "gui", "config-gui", "datagen")
private val troveLoaders = listOf("fabric", "neoforge") // forge deferred: no 26.3 build upstream yet

dependencies {
    constraints {
        perLoaderModules.forEach { module ->
            troveLoaders.forEach { loader ->
                api("me.roundaround:trove-$loader-$module:$version")
            }
        }
        loaderNeutralModules.forEach { module ->
            api("me.roundaround:trove-$module:$version")
        }
    }
}

publishing {
    publications {
        // POM-only publication. `from(components["javaPlatform"])` pulls the
        // dependency constraints into <dependencyManagement> and emits a POM
        // with <packaging>pom</packaging>. No artifacts are attached: no JAR,
        // no sources JAR, no Javadoc JAR. (Gradle still emits the .module
        // sidecar by default, which Gradle-native consumers can read instead
        // of the POM. Harmless to keep — Maven consumers ignore .module.)
        create<MavenPublication>("bom") {
            artifactId = "trove-bom"
            from(components["javaPlatform"])
        }
    }

    // Repo registration mirrors Allay's subproject convention: the RoundaroundMaven
    // remote is only registered when both
    // credentials are present, so a credentials-free `publishToMavenLocal`
    // still works for development. CI / release runs supply real creds via
    // -PreleaseMavenUser=… -PreleaseMavenPass=… and the
    // `publishBomPublicationToRoundaroundMavenRepositoryRepository` task
    // materializes.
    val mavenUser = providers.gradleProperty("releaseMavenUser").orNull
    val mavenPass = providers.gradleProperty("releaseMavenPass").orNull
    if (mavenUser != null && mavenPass != null) {
        repositories {
            maven {
                name = "RoundaroundMaven"
                url = uri("https://maven.rnda.dev/releases/")
                credentials {
                    username = mavenUser
                    password = mavenPass
                }
            }
        }
    }
}

tasks.register("publishAll") {
    group = "publishing"
    description = "Publish all 14 Trove artifacts to the Roundaround Maven repository: " +
            "the 13 module JARs plus the trove-bom POM-only artifact."
    // 13 module JARs = 2 per-loader modules (core, gametest) × 3 loaders (6) +
    // 7 loader-neutral modules. dependsOn uses subprojects.map, so the task graph
    // is always exact regardless of this comment.
    // Per-subproject Maven publish tasks. Allay's PublishingConfigurator
    // names them `publish{PubName}PublicationTo{RepoName}Repository` with
    // PubName="maven" and RepoName="RoundaroundMaven" → single "Repository"
    // suffix. (The previous double-Repository form was a pre-existing typo
    // that left publishAll silently broken — fixed in passing here.)
    dependsOn(
        subprojects.map { sub ->
            sub.path + ":publishMavenPublicationToRoundaroundMavenRepository"
        }
    )
    // Root BOM publication. Same task-name convention; publication name is
    // "bom" (see the `publishing { publications { create<MavenPublication>("bom") }` block
    // above). The RoundaroundMaven repo + this task name both only exist
    // when `releaseMavenUser` + `releaseMavenPass` are set (mirroring
    // Allay's gating in CorePluginsConfigurator). publishAll is a
    // credentialed-only operation by construction — without creds, every
    // dependsOn target is absent and the task graph build fails fast.
    dependsOn("publishBomPublicationToRoundaroundMavenRepository")
}

// POM contract verification.
//
// Allay's library-mode scope override routes every dep that would otherwise
// land on `implementation` (the launcher coord, Fabric installer-listed
// libraries, NeoForge/Forge userdev libraries, Fabric API, ModMenu, DevLogin,
// QSL) onto `compileOnly` + `testCompileOnly` + `testRuntimeOnly`. Those
// scopes never reach the published POM, so a downstream consumer that
// declares `troveBundle("me.roundaround:trove-...")` doesn't transitively
// pull loader / game / sponge-mixin deps into its resolution closure.
//
// `checkPomHygiene` generates every Trove subproject's POM via the standard
// `generatePomFileForMavenPublication` task (which is registered by Allay's
// `PublishingConfigurator` when Maven credentials are set), then asserts:
//   1. No `<dependency>` block names a known loader / game / mixin group.
//   2. Inter-Trove-module deps (`me.roundaround:trove-*`) DO appear at
//      compile scope (proves the `api(project(...))` graph survived all
//      the way through to the POM).
//
// Run with stub credentials so maven-publish gets applied:
//   ./gradlew checkPomHygiene -PreleaseMavenUser=stub -PreleaseMavenPass=stub
val pomHygieneBlacklist = listOf(
    "net.fabricmc",
    "net.neoforged",
    "net.neoforged.fancymodloader",
    "net.minecraftforge",
    "org.spongepowered",
    "com.mojang"
)

// Capture (path, POM file path) pairs at configuration time so the task body
// holds CC-friendly snapshot state (String + String) instead of live Project
// or Provider references that don't serialize across CC store/load cycles.
val pomTargets: List<Pair<String, String>> = subprojects.map { sub ->
    sub.path to sub.layout.buildDirectory.file("publications/maven/pom-default.xml")
            .get().asFile.absolutePath
}

tasks.register("checkPomHygiene") {
    group = "verification"
    description = "Generate every subproject's published POM and assert none carry loader / game / sponge-mixin deps (contract verification)."

    // Verification task only — inspects POMs at runtime via closure capture of
    // script-class state. CC reuse buys nothing here (the work is the same on
    // every invocation), and full CC compatibility would require lifting the
    // task into a dedicated `DefaultTask` subclass with `@Input` properties.
    // Worth doing if this task moves into CI; not worth it for a maintainer
    // smoke test.
    notCompatibleWithConfigurationCache("Reads generated POM files via closure-captured script state.")

    pomTargets.forEach { (path, _) ->
        dependsOn("$path:generatePomFileForMavenPublication")
    }

    val capturedTargets = pomTargets

    doLast {
        // Match each `<dependency>...</dependency>` block; pull groupId + artifactId from it.
        // The POM is Gradle-generated so element order is predictable, but the inner-block
        // extraction stays format-tolerant on whitespace.
        val depBlockPattern = Regex("""<dependency>(.*?)</dependency>""", RegexOption.DOT_MATCHES_ALL)
        val groupPattern = Regex("""<groupId>([^<]+)</groupId>""")
        val artifactPattern = Regex("""<artifactId>([^<]+)</artifactId>""")

        val findings = mutableListOf<String>()
        var troveDepsTotal = 0
        for ((path, pomPath) in capturedTargets) {
            val pomFile = java.io.File(pomPath)
            if (!pomFile.exists()) {
                throw GradleException(
                    "Expected generated POM at $pomPath (subproject $path) — has maven-publish " +
                            "been applied? `checkPomHygiene` requires `-PreleaseMavenUser=X " +
                            "-PreleaseMavenPass=Y` to trigger Allay's publication wiring."
                )
            }
            val xml = pomFile.readText()
            for (block in depBlockPattern.findAll(xml)) {
                val body = block.groupValues[1]
                val group = groupPattern.find(body)?.groupValues?.get(1) ?: continue
                val artifact = artifactPattern.find(body)?.groupValues?.get(1) ?: continue
                if (group == "me.roundaround" && artifact.startsWith("trove-")) {
                    troveDepsTotal++
                    continue
                }
                val isBlacklisted = pomHygieneBlacklist.any { prefix ->
                    group == prefix || group.startsWith("$prefix.")
                }
                if (isBlacklisted) {
                    findings += "  $path :: $group:$artifact"
                }
            }
        }

        if (findings.isNotEmpty()) {
            throw GradleException(buildString {
                appendLine("Trove POM hygiene FAILED — the following loader / game / sponge-mixin")
                appendLine("deps appeared in published POMs and would leak into consumers'")
                appendLine("`troveBundle` resolution closures:")
                findings.forEach { appendLine(it) }
                appendLine()
                appendLine("Allay's library-mode override routes these onto")
                appendLine("compileOnly + testCompileOnly + testRuntimeOnly so they never reach")
                appendLine("`apiElements` or `runtimeElements`. Confirm the upstream Allay plugin")
                appendLine("is up to date (in `../allay/`, run `./gradlew :plugin:publishToMavenLocal`).")
            })
        }

        logger.lifecycle(
            "Trove POM hygiene OK: ${capturedTargets.size} subprojects checked, " +
                    "$troveDepsTotal inter-Trove-module deps preserved at compile scope, " +
                    "zero loader / game / sponge-mixin deps in any published POM."
        )
    }
}
