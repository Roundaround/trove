# Trove — Specification

Trove is a Minecraft modding library that provides reusable building blocks (events,
GUI, config, observables, networking) which consumer mods compose into finished
features. It ships cross-loader (Fabric, NeoForge, Forge) and is consumed by the **Allay**
Gradle plugin, which bundles selected Trove modules into the consumer mod's JAR with
package relocation and namespace rewriting.

This document is the **specification for a new project**, written end-state-only. It is
intended to be followed to generate Trove from scratch.

> **Plugin name assumption.** This spec calls the consumer-side Gradle plugin **Allay**.
> If the team picks **Tailor** instead, "Allay" is a global find/replace; nothing else
> in this spec changes.

## 1. Source heritage

Trove inherits its API surface and substantive implementation from
**roundalib** ([github.com/Roundaround/mc-fabric-roundalib](https://github.com/Roundaround/mc-fabric-roundalib)),
a single-loader Fabric library by the same team. The intent is to reuse the original
Java sources, mixin configs, and resource layout where they remain applicable, while
shedding three pieces of historical baggage:

- The source-extraction consumer model (Trove uses binary distribution).
- Single-loader Fabric coupling (Trove ships Fabric / NeoForge / Forge from day one).
- The custom Gradle plugin in the library's own build (Trove uses stock Gradle plus a
  `buildSrc` convention plugin family).

The *what* of Trove is largely roundalib's API surface. The *how* is the architecture
described in this document. §16 maps roundalib code to Trove subprojects.

## 2. Goals

- **Multi-loader from day one.** Every module ships Fabric, NeoForge, and Forge artifacts.
- **Binary consumption.** Consumer mods resolve Trove as a normal Maven dependency.
- **Loader-neutral common code.** All non-trivial logic lives in `common` subprojects
  with no loader-API imports.
- **Custom compatibility layer.** Loader divergence is bridged either by
  ServiceLoader-resolved platform services or by library-owned mixins firing
  library-owned events — never by importing a loader's event API into common code.
- **Stock Gradle build.** The library's own build uses standard plugins
  (`java-library`, `maven-publish`, the per-loader toolchains) plus a `buildSrc`
  convention plugin set; no custom-plugin dependency in the library project.
- **Standalone runnable.** Each module under each loader can be loaded as its own mod
  for development without involving the Allay plugin.

## 3. Non-goals

- No support for loaders other than Fabric, NeoForge, and Forge.
- No public stability guarantees on internal packages (`*.internal.*`).
- No backward compatibility with roundalib coordinates, package roots, or asset
  namespaces. Trove is a new project, not a continuation.

## 4. Coordinates, versioning, distribution

- **Group:** `me.roundaround.trove`.
- **Artifact ID:** `trove-{moduleId}-{loader}`. Examples: `trove-core-fabric`,
  `trove-gui-neoforge`, `trove-config-forge`.
- **Version format:** `{libVersion}+{minecraftVersion}` for releases,
  `{libVersion}+{minecraftVersion}-SNAPSHOT` for snapshots. The `+{minecraftVersion}`
  suffix is metadata identifying the targeted game version, not a semver component.
  Consumers do not write the suffix themselves — the Allay plugin assembles it from the
  consumer's Minecraft version.
- **Java target:** `--release 25`, UTF-8 source encoding.
- **Repositories:** `https://maven.rnda.dev/releases/` (releases) and
  `https://maven.rnda.dev/snapshots/` (snapshots).
- **Per artifact:** both a binary JAR (no classifier) and a sources JAR (`:sources`).
  The Allay plugin consumes only the binary at consumer build time; the sources JAR
  exists for IDE attach.

## 5. Module catalog

Six modules. Each is published as a family of three loader-suffixed Maven artifacts.

| Module ID | Has mixins | Has assets | Source-level deps |
|---|---|---|---|
| `core` | yes | yes | (none) |
| `observables` | no | no | (none) |
| `gui` | yes | yes | `core` |
| `config` | no | no | `core` |
| `config-gui` | no | (some) | `core`, `gui`, `config` |
| `network` | no | no | `core` |

Source-level dependencies are expressed as standard Maven dependencies in each module's
POM. The Allay plugin's resolution at consumer build time is **detached and
non-transitive**, so consumers must select every module they want directly — selecting
`config-gui` does not transitively pull in `config` and `gui`. A consumer that selects
an incomplete set will fail to compile against the library; that is the intended
diagnostic.

The dependency graph is acyclic. Code in `core` must not reference any sibling module.
Code in `observables` must not reference any sibling module.

Module sketches (descriptive; the source tree is authoritative):

- **core** — `Trove` mod entrypoint, logger, `event/*` (Minecraft client lifecycle,
  resource manager, screen input — all backed by Trove's own event bus, see §8.2),
  `util/*`, `mixin/*` against `Screen`, `Minecraft`, `Pack`, `ServerPacksSource`.
  Hosts `BundleInfo` (§9) and the `Platform` accessor (§8.1).
- **observables** — Reactive primitives (observables, derived observables,
  subscriptions). Pure JVM, no game classes.
- **gui** — Layout primitives, widgets, screen scaffolding; mixins against GUI
  internals. Ships widening rules for selected vanilla members (§13.8).
- **config** — Config schema, file IO, value types. No GUI.
- **config-gui** — Screens that render `config` schemas.
- **network** — Helpers around vanilla networking primitives.

## 6. Project layout

The repository is a multi-project Gradle build. Each module fans out into four
subprojects: one loader-neutral `common` and one per loader.

```
trove/
├── settings.gradle.kts
├── build.gradle.kts                         # root: empty / shared config only
├── gradle.properties                        # libVersion, mc/loader versions, ...
├── buildSrc/
│   ├── build.gradle.kts
│   └── src/main/kotlin/
│       ├── trove-common.gradle.kts
│       ├── trove-fabric.gradle.kts
│       ├── trove-neoforge.gradle.kts
│       └── trove-forge.gradle.kts
└── modules/
    ├── core/
    │   ├── common/   # bundled into each loader JAR; not published on its own
    │   │   ├── build.gradle.kts
    │   │   └── src/main/{java,resources}
    │   ├── fabric/   # publishes me.roundaround.trove:trove-core-fabric
    │   ├── neoforge/ # publishes me.roundaround.trove:trove-core-neoforge
    │   └── forge/    # publishes me.roundaround.trove:trove-core-forge
    ├── observables/  (same shape)
    ├── gui/
    ├── config/
    ├── config-gui/
    └── network/
```

`settings.gradle.kts`:

```kotlin
pluginManagement {
  repositories {
    mavenCentral()
    gradlePluginPortal()
    maven("https://maven.fabricmc.net/")
    maven("https://maven.neoforged.net/releases/")
    maven("https://maven.minecraftforge.net/")
  }
}

rootProject.name = "trove"

val modules = listOf("core", "observables", "gui", "config", "config-gui", "network")
val loaders = listOf("common", "fabric", "neoforge", "forge")

for (m in modules) for (l in loaders) {
  include(":$m:$l")
  project(":$m:$l").projectDir = file("modules/$m/$l")
}
```

`common` is **not published** as its own Maven artifact. Its compiled output is
bundled into each loader-specific JAR (§13.5). This trades a small amount of disk for
a clean consumer-facing contract: one artifact per module per loader.

## 7. Code organization

Three rules govern where code lives:

1. **`common` does not import any loader package.** Not `net.fabricmc.*`, not
   `net.neoforged.*`, not `net.minecraftforge.*`. Imports of `net.minecraft.*` are
   permitted (the game itself is loader-neutral at the API level Trove targets).
2. **`common` imports the compatibility layer** (§8) for everything that diverges
   between loaders: events, entrypoint registration, environment side checks, network
   channel registration.
3. **Loader subprojects depend on `common`** and ship the implementations of the
   compatibility-layer service interfaces, plus their loader-specific manifest and
   entrypoint adapter.

Package roots:

| Subproject | Package root |
|---|---|
| All `common` | `me.roundaround.trove.*` |
| All `fabric` | `me.roundaround.trove.fabric.*` |
| All `neoforge` | `me.roundaround.trove.neoforge.*` |
| All `forge` | `me.roundaround.trove.forge.*` |

Loader subprojects are intentionally narrow: declare the loader manifest, expose the
loader's bootstrap to call into `common`'s `init()`, and provide loader-side `Platform`
service implementations. The interesting code lives in `common`.

| Code kind | Subproject |
|---|---|
| Game-API calls (`net.minecraft.*`) | `common` |
| Mixin classes (`me.roundaround.trove.mixin.*`) | `common` (Mixin itself is loader-neutral) |
| Mixin config files (`*.mixins.json`) | `common`, listed by reference in each loader's manifest |
| `fabric.mod.json` | `fabric` |
| `META-INF/neoforge.mods.toml` | `neoforge` |
| `META-INF/mods.toml` | `forge` |
| Loader entrypoint adapters | loader subproject |
| `Platform` service implementations | loader subproject |
| `BundleInfo` (in `core/common`) | `common` |
| Lang files | `common` |
| Other assets | `common` |

## 8. Loader compatibility layer

`common` cannot import loader APIs. Wherever loader behavior must be invoked, the
library calls into a **loader-neutral compatibility layer** owned by `common` and
implemented per loader. Two strategies, chosen per call site by what's available.

### 8.1. Strategy A: ServiceLoader-resolved platform services

For non-event APIs that have a single canonical implementation per loader (e.g.,
"register a network channel," "is this a client environment?"):

`common` declares a Java interface:

```java
package me.roundaround.trove.platform;

public interface PlatformServices {
  boolean isClient();
  boolean isModLoaded(String modId);
  String getLoaderName();
  Path getConfigDir();
  NetworkChannelRegistrar networkChannels();
  // ...
}
```

`common` exposes a static accessor that resolves the implementation through
`java.util.ServiceLoader`:

```java
public final class Platform {
  private static final PlatformServices INSTANCE =
      ServiceLoader.load(PlatformServices.class).findFirst()
          .orElseThrow(() -> new IllegalStateException("No PlatformServices on classpath"));
  public static PlatformServices get() { return INSTANCE; }
  private Platform() {}
}
```

Each loader subproject ships an implementation under
`me.roundaround.trove.{loader}.platform.{Loader}PlatformServices` plus a
`META-INF/services/me.roundaround.trove.platform.PlatformServices` file pointing at it.

This is the default mechanism. Use it whenever the abstraction is a one-shot lookup.

### 8.2. Strategy B: Library-owned events fired from custom Mixins

Some loader divergence cannot be reasonably bridged with a service interface — the
divergence is in *how the game itself is hooked*, not in a separate API. Examples:

- Events for "screen opened," "client tick," "resource manager reloaded." On Fabric
  these are Fabric API events; on NeoForge they are NeoForge events; on Forge they are
  Forge events. The hook point is inside vanilla code in each case.
- Network packet registration and decode (the handshake differs across loaders).
- Some renderable lifecycle hooks.

For these, `common` ships:

1. **A library-owned event bus** under `me.roundaround.trove.eventbus.*`, with the
   same shape as Fabric API's `Event`/`EventFactory` types but no Fabric dependency.
2. **A custom Mixin against vanilla** that fires the library's own event when the
   relevant vanilla code path runs.

For example, `MinecraftClientEvents` in `core/common` exposes `Event<Init>`,
`Event<Close>`, `Event<HandleInput>` using Trove's own `Event`/`EventFactory`. A Mixin
against `Minecraft` invokes those events directly from inside vanilla code paths. The
events fire identically under all three loaders because Mixin itself is loader-neutral.

### 8.3. When to use each

- **Strategy A** when the abstraction is a question with an answer, asked at a specific
  moment ("is the client running? give me the config dir; register this channel").
- **Strategy B** when the abstraction is a stream of events emitted from vanilla code
  paths, where each loader would otherwise want its own subscription API.

Strategy B is preferred where viable because it removes the loader API dependency
entirely, at the cost of carrying a Mixin instead. Strategy A is preferred where the
behavior is already a one-shot platform service and a Mixin would be overkill.

## 9. The `BundleInfo` contract

The library declares a class `me.roundaround.trove.gen.BundleInfo` in `core/common`:

```java
package me.roundaround.trove.gen;

public final class BundleInfo {
  public static final String MOD_ID = "trove";
  public static final String GROUP_ID = "me.roundaround.trove";
  public static final String VERSION = "<library version>";
  public static final String MINECRAFT_VERSION = "<library MC target>";
  public static final String FULL_VERSION = VERSION + "+" + MINECRAFT_VERSION;
  public static final String LOADER = "fabric";

  private BundleInfo() {}
}
```

Constraints on the class shape:

- **Single class, single file, single source of truth.** No methods, no nested types,
  no fields of types other than `String`. The Allay plugin's generator emits exactly
  this shape; any divergence breaks linkage against the generated version.
- **Standalone-coherent defaults.** The shipped values make standalone runs work
  without involving the Allay plugin.
- **Replaced at consumer build time.** The Allay plugin generates a consumer-specific
  `BundleInfo` into the consumer's source set with the consumer's mod ID, group,
  version, target Minecraft version, and chosen loader. Shadow excludes Trove's stub
  from the bundled JAR so the generated version is the only one that ships.
- **Lives in `core/common` only.** The other modules import it. Every module that
  needs `BundleInfo` declares a normal Maven dependency on `trove-core-{loader}`.
- **Generated at library build time** from `gradle.properties` so the library's own
  values cannot drift (§13.4).

Field semantics:

| Field | Meaning |
|---|---|
| `MOD_ID` | The **consumer** mod's ID. Use everywhere library code would otherwise reference `"trove"` to namespace runtime resources. |
| `GROUP_ID` | The consumer mod's Maven group. Diagnostic / logging use. |
| `VERSION` | The consumer mod's version, no game-version suffix. |
| `MINECRAFT_VERSION` | The targeted game version. |
| `FULL_VERSION` | `{VERSION}+{MINECRAFT_VERSION}`, precomputed. |
| `LOADER` | One of `fabric`, `neoforge`, `forge`. |

Library code reads `BundleInfo.MOD_ID` for any consumer-namespaced resource access.
For loader feature gating, prefer `Platform.get().getLoaderName()` (Strategy A,
ServiceLoader-resolved) over `BundleInfo.LOADER` — they agree at consumer build time,
but the service form is easier to mock in tests and survives static-init reordering.

## 10. Asset, lang, and mixin authoring conventions

### 10.1. Asset references in code

Every `Identifier.of(...)` call (and any other API that produces a resource path,
registry key, or namespaced lookup) must use `BundleInfo.MOD_ID` as the namespace,
**not** the literal `"trove"`:

```java
// WRONG — points at assets/trove/textures/... at runtime, which doesn't exist
// after the consumer-side Shadow rewrites the path.
Identifier.of("trove", "textures/gui/widgets.png");

// CORRECT — points at assets/{consumerModId}/textures/...
Identifier.of(BundleInfo.MOD_ID, "textures/gui/widgets.png");
```

Resources on disk live under `assets/trove/...` in the published library JAR. The
Allay plugin's Shadow step rewrites the prefix to `assets/{consumerModId}/...` at
consumer JAR-assembly time, and `BundleInfo.MOD_ID` agrees with the rewritten path.

Audit targets: `Identifier.of("trove", ...)`, builtin pack IDs, registry keys, sound
event IDs, user-visible log prefixes, telemetry tags.

### 10.2. Lang files

Lang files live at `assets/trove/lang/{lang}.json`. Within a file:

- Use `${modId}.foo.bar` for keys whose audience is the **consumer's** UI — text the
  library renders in screens/widgets that should appear under the consumer mod's brand.
  The Allay plugin expands `${modId}` to the consumer's mod ID at consumer build time.
  These keys are dead in standalone mode (Minecraft will not match them).
- Use `trove.foo.bar` for keys whose audience is the **library's own** test/dev UI —
  text shown only when the library is run standalone. Live in standalone mode;
  unreachable noise in consumer mode.

The two key forms can coexist in one file. The Allay plugin's expansion only touches
the literal `${modId}` token; `trove.*` keys pass through untouched.

`${modId}` is also expanded inside lang **values** (rare but supported). No other
tokens are honored.

### 10.3. Mixin configs

Each module that ships mixins ships one mixin config at the resources root, named
`trove-{moduleId}.mixins.json` (e.g., `trove-core.mixins.json`,
`trove-gui.mixins.json`). Standard Mixin config structure: `required`, `minVersion`,
`package`, `injectors`, plus any of `mixins`/`client`/`server`.

The `package` field points at the library's natural package (e.g.,
`me.roundaround.trove.mixin`). The Allay plugin rewrites this textually at consumer
JAR-assembly time.

Library mixin configs **must** be enumerated in each loader subproject's manifest
(§11). The Allay plugin discovers mixin configs by reading the manifest, not by
scanning the JAR. Configs not listed are silently dropped.

The library does **not** prefix its mixin config file names with the consumer mod ID
defensively — the Allay plugin renames each file with the `{consumerModId}.` prefix
at consumer build time.

Mixin-extension fields specific to one loader (e.g., Fabric's custom plugin classes
that import Fabric APIs) are **forbidden** in `common` mixin configs. Use the
universal subset that all three loaders honor.

## 11. Per-loader manifests and entrypoints

Each loader subproject ships its own mod manifest. The library does not duplicate the
mixin list across manifests — each loader subproject lists the mixin configs from its
own `common` dependency.

### 11.1. Fabric — `fabric.mod.json`

Standard Fabric mod manifest at the JAR root. Lists Trove's entrypoints, dependencies,
and mixin configs in the `mixins` array.

### 11.2. NeoForge — `META-INF/neoforge.mods.toml`

Standard NeoForge manifest. Mixin configs listed under `[[mixins]]` blocks. Mod ID,
loader version range, and dependencies declared per the NeoForge schema.

### 11.3. Forge — `META-INF/mods.toml`

Standard Forge manifest. Mixin configs referenced via Forge's mixin extension TOML
block.

### 11.4. Entrypoints

Trove uses the Allay plugin's `@Entrypoint(...)` annotation (from the plugin's `:api`
artifact, §12) on its entrypoint classes in `common`. The Allay plugin's annotation
scanner picks them up at consumer build time and emits the loader-appropriate wiring
into the consumer's manifest.

The library also lists the same entrypoints in each loader subproject's manifest
under the loader's standard entrypoints key, so the library can run as a standalone
mod without involving the Allay plugin. The double-listing is intentional: the
standalone manifest covers solo dev/test runs, the annotations cover
consumer-build-time discovery.

Each loader subproject ships a thin `Trove{Loader}Initializer` class that the
loader's bootstrap calls into; this class delegates to `common`'s `init()` logic,
plus any loader-specific bootstrap (e.g., NeoForge event-bus registration).

## 12. Annotations from the Allay plugin's `:api` artifact

Trove uses three annotations from the Allay plugin's `:api` artifact at compile time:

- `@Entrypoint(...)` — declares mod entrypoints for the Allay scanner to discover.
- `@MixinEnv(...)` — declares the environment a mixin should run in.
- `@InjectedInterface(...)` — declares interfaces injected onto vanilla classes.

Added as a `compileOnly` dependency from each `common` subproject:

```kotlin
compileOnly("me.roundaround:allay-gradle:$allayApiVersion:api")
```

The annotations use `@Retention(RetentionPolicy.CLASS)`, which is correct for the
consumer-side ASM scan to read them off the published binary. The library does not
need to do anything special to preserve them.

## 13. Build system

Trove's build uses stock Gradle plugins plus a `buildSrc` convention plugin family.
There is no dependency on the Allay plugin (or any other custom plugin) in the
library's own build.

### 13.1. Convention plugin family

Four convention plugins under `buildSrc/src/main/kotlin/`, one per role:

- **`trove-common.gradle.kts`** — for `modules/{X}/common` subprojects. Loader-neutral
  compile setup; Minecraft and JetBrains annotations as `compileOnly` so common
  compiles without a loader on the classpath. No published artifact. Wires up
  `BundleInfo` generation on demand (§13.4).
- **`trove-fabric.gradle.kts`** — for `modules/{X}/fabric`. Applies Fabric Loom (or
  the 26.1+ successor); depends on `:{X}:common`; sets up the Fabric standalone-run
  task; configures publishing of `trove-{X}-fabric`.
- **`trove-neoforge.gradle.kts`** — for `modules/{X}/neoforge`. Applies the NeoForge
  toolchain (NeoGradle / ModDevGradle); equivalent setup.
- **`trove-forge.gradle.kts`** — for `modules/{X}/forge`. Applies ForgeGradle;
  equivalent setup.

Each module's `build.gradle.kts` collapses to the per-module delta:

```kotlin
// modules/gui/fabric/build.gradle.kts
plugins { id("trove-fabric") }

base.archivesName = "trove-gui-fabric"

dependencies {
  api(project(":core:fabric"))
  modImplementation("net.fabricmc.fabric-api:fabric-api:$fabricVersion+$minecraftVersion")
}
```

### 13.2. Reference convention plugin: `trove-fabric.gradle.kts`

Sketch of the Fabric convention plugin (NeoForge and Forge follow the same pattern
with their respective toolchains and publishing wiring):

```kotlin
plugins {
  id("net.fabricmc.fabric-loom")
  id("java-library")
  id("maven-publish")
}

val libVersion: String by project
val minecraftVersion: String by project
val loaderVersion: String by project
val allayApiVersion: String by project
val jetbrainsAnnotationsVersion: String by project

group = "me.roundaround.trove"
version = "$libVersion+$minecraftVersion"

java {
  toolchain { languageVersion = JavaLanguageVersion.of(25) }
  withSourcesJar()
}

tasks.withType<JavaCompile>().configureEach {
  options.encoding = "UTF-8"
  options.release = 25
}

// Trove targets Minecraft 26.1+: named names are runtime-stable, no remap needed.
extensions.extraProperties["fabric.loom.disableObfuscation"] = "true"

repositories {
  maven("https://maven.rnda.dev/releases/") { name = "RoundaroundMaven" }
}

dependencies {
  minecraft("com.mojang:minecraft:$minecraftVersion")
  modImplementation("net.fabricmc:fabric-loader:$loaderVersion")

  compileOnly("org.jetbrains:annotations:$jetbrainsAnnotationsVersion")
  compileOnly("me.roundaround:allay-gradle:$allayApiVersion:api")

  // Bundle this module's common output into the published Fabric JAR (§13.5).
  val commonProj = project(":${project.parent!!.name}:common")
  implementation(commonProj)
  include(commonProj)
}

publishing {
  publications {
    create<MavenPublication>("maven") {
      from(components["java"])
      groupId = project.group.toString()
      artifactId = base.archivesName.get()
      version = project.version.toString()
    }
  }
  repositories {
    maven {
      name = "RoundaroundMaven"
      url = uri("https://maven.rnda.dev/releases/")
      credentials(PasswordCredentials::class)
    }
  }
}
```

`fabric.loom.disableObfuscation` switches off the remap pass — Trove targets Minecraft
26.1+, where named names are runtime-stable. The NeoForge and Forge equivalents apply
the corresponding flag in their toolchain.

### 13.3. `gradle.properties`

```
org.gradle.jvmargs=-Xmx8G
org.gradle.parallel=true

libVersion=1.0.0
minecraft_version=26.1
loader_version=0.18.5
fabric_version=0.144.3
neoforge_version=...
forge_version=...
allay_api_version=1.0.0
jetbrains_annotations_version=24.1.0
```

Maven publishing credentials read from `selfHostedMavenUser` / `selfHostedMavenPass`
project properties (or the team's standard names).

### 13.4. `BundleInfo` generation

The `BundleInfo` class is generated at compile time from project properties so its
values cannot drift from `gradle.properties`. Defined in `trove-common.gradle.kts`
(every `common` subproject can opt in; only `core/common` actually wires it into the
source set):

```kotlin
val generateBundleInfo by tasks.registering {
  val outDir = layout.buildDirectory.dir("generated/sources/bundleInfo/java")
  outputs.dir(outDir)

  val libVersion = project.version.toString().substringBefore("+")
  val mcVersion = project.providers.gradleProperty("minecraft_version").get()

  inputs.property("libVersion", libVersion)
  inputs.property("minecraftVersion", mcVersion)

  doLast {
    val pkgDir = outDir.get().asFile.resolve("me/roundaround/trove/gen")
    pkgDir.mkdirs()
    pkgDir.resolve("BundleInfo.java").writeText("""
      package me.roundaround.trove.gen;

      public final class BundleInfo {
        public static final String MOD_ID = "trove";
        public static final String GROUP_ID = "me.roundaround.trove";
        public static final String VERSION = "$libVersion";
        public static final String MINECRAFT_VERSION = "$mcVersion";
        public static final String FULL_VERSION = VERSION + "+" + MINECRAFT_VERSION;
        public static final String LOADER = "fabric";

        private BundleInfo() {}
      }
    """.trimIndent())
  }
}

sourceSets.main { java.srcDir(generateBundleInfo) }
```

The shipped `LOADER = "fabric"` is the default in the published binary. Each loader's
standalone-run harness regenerates `BundleInfo` with its own `LOADER` value
(`"neoforge"`, `"forge"`) so `:core:neoforge:runClient` sees the right value without
changing the shipped binary.

### 13.5. Common-into-loader bundling

`common` is not a published artifact. Its compiled output is bundled into each
loader-specific JAR using the loader's normal "include this project" mechanism:

- **Fabric:** Loom's `include(project(":..."))` plus `implementation`.
- **NeoForge:** the equivalent in NeoGradle / ModDevGradle (typically a configuration
  that gets folded into the assembled JAR).
- **Forge:** the equivalent in ForgeGradle.

The result is that `me.roundaround.trove:trove-core-fabric` contains both `common`'s
and `fabric`'s classes. This is the simplest model for consumers: one artifact per
module per loader; no `common` JAR to chase.

### 13.6. Published artifacts

Per module, six artifacts per version:

```
me.roundaround.trove:trove-core-fabric:{libVersion}+{mcVersion}              (binary)
me.roundaround.trove:trove-core-fabric:{libVersion}+{mcVersion}:sources      (sources)
me.roundaround.trove:trove-core-neoforge:{libVersion}+{mcVersion}            (binary)
me.roundaround.trove:trove-core-neoforge:{libVersion}+{mcVersion}:sources    (sources)
me.roundaround.trove:trove-core-forge:{libVersion}+{mcVersion}               (binary)
me.roundaround.trove:trove-core-forge:{libVersion}+{mcVersion}:sources       (sources)
```

Times six modules.

### 13.7. JAR shape

Every published binary JAR must contain:

- `.class` files in the natural `me.roundaround.trove.*` package family (plus the
  loader subpackage `me.roundaround.trove.{loader}.*`). Do **not** pre-rewrite to a
  private namespace — the Allay plugin's Shadow step on the consumer side handles
  relocation.
- Resources under `assets/trove/...`. Do **not** pre-rewrite the path prefix.
- Lang files at `assets/trove/lang/{lang}.json` with `${modId}` placeholders preserved
  (not pre-expanded).
- Mixin config files at the JAR root, listed in the loader's manifest's mixins block.
  The `package` field references the library's own package.
- `me.roundaround.trove.gen.BundleInfo.class` with library-default values.
- A standalone manifest at the JAR root (`fabric.mod.json` /
  `META-INF/neoforge.mods.toml` / `META-INF/mods.toml`) identifying the module as a
  runnable mod for development.
- `META-INF/services/me.roundaround.trove.platform.PlatformServices` plus the
  implementation class for that loader.

`@Mixin`, `@Entrypoint`, `@MixinEnv`, and `@InjectedInterface` annotations on library
types must survive into the published binary at class-file retention so the
consumer-side ASM scan can read them. The Allay plugin's `:api` annotation retentions
already provide this — no extra build configuration needed.

### 13.8. Access transformers vs. classtweaker

Where the library needs to widen visibility on vanilla members, each loader subproject
ships the loader's appropriate mechanism:

- **Fabric:** `*.classtweaker` file referenced from `fabric.mod.json`.
- **NeoForge:** `META-INF/accesstransformer.cfg`.
- **Forge:** `META-INF/accesstransformer.cfg`.

The widening rules are sourced once from a `common`-side input (e.g.,
`modules/{X}/common/src/main/resources/widenings.txt`) and translated into each
loader's format by a small generator task in the convention plugin. Library code in
`common` then calls the widened members without each loader subproject having to
author the AT or classtweaker by hand.

### 13.9. Convenience tasks

The convention plugins define a few aliases for common workflows:

- `publishLocal` — publish all artifacts to Maven Local. Useful for the consumer-side
  Allay plugin's `local = true` resolution mode during cross-repo development.
- `publishRelease` — publish all artifacts to the release Maven repo. Requires
  credentials.
- Each loader subproject's standard `runClient` / `runServer` tasks from the loader
  toolchain run that module standalone (§15).

## 14. Consumer-side integration

This section describes the contract the Allay plugin honors when bundling Trove into
a consumer mod's JAR. It is reproduced here so the library knows what shape its output
must satisfy. The plugin's internals are not Trove's responsibility, but the
contract — what the plugin reads from the JAR and what it does with it — defines what
the library must publish.

### 14.1. Resolution

For each Trove module the consumer selects, the Allay plugin resolves
`me.roundaround.trove:trove-{moduleId}-{loader}:{libVersion}+{mcVersion}` on a
detached, **non-transitive** configuration. POM-level inter-module dependencies are
ignored — the consumer must select every module they want directly.

The plugin's DSL on the consumer side looks like:

```kotlin
allay {
  trove {
    version = "1.0.0"
    local = true   // also resolve from Maven Local with an exclusive content filter
    modules.set(setOf(TroveModule.CORE, TroveModule.GUI))
  }
}
```

The consumer's chosen loader (`fabric` / `neoforge` / `forge`) is set at the plugin
level and the plugin appends the loader suffix to each module ID when forming the
dependency notation.

### 14.2. What the plugin does with each resolved JAR

1. **Reads** the JAR's loader manifest to enumerate the module's mixin configs.
2. **Scans** the JAR's classes for Allay-plugin annotations (`@Entrypoint`, `@Mixin`,
   `@MixinEnv`, `@InjectedInterface`) and folds them into the consumer's annotation
   inventory.
3. **Reads** the JAR's lang files; expands `${modId}` against the consumer's mod ID;
   merges into the consumer's lang outputs.
4. **Generates** a consumer-specific `BundleInfo` class in the consumer's source set
   with consumer values; configures Shadow to exclude Trove's stub from the bundled
   JAR.
5. **Shadow-bundles** the JAR into the consumer JAR, applying:
   - **Class relocation:** `me.roundaround.trove` →
     `{consumerGroupId}.{consumerModId}.trove`.
   - **Asset path rewrite:** `assets/trove/` → `assets/{consumerModId}/`.
   - **Mixin config file rename:** `trove-{moduleId}.mixins.json` →
     `{consumerModId}.trove-{moduleId}.mixins.json`.
   - **Mixin config text rewrite:** any occurrence of `me.roundaround.trove` in
     `*.mixins.json` files at the JAR root is replaced with
     `{consumerGroupId}.{consumerModId}.trove`. (Shadow's class relocation only
     touches bytecode; this `doLast` text pass handles the JSON `package` field.)
   - **Loader manifest text rewrite:** same replacement in the consumer's loader
     manifest.
   - **Service file relocation:** `META-INF/services/me.roundaround.trove.*` is
     renamed and its contents rewritten to match the relocated package.
   - **Exclusions:** Trove's loader manifest, lang files (already merged), and
     `BundleInfo` stub are excluded from the bundled output.

### 14.3. Net runtime placement in the consumer JAR

| Kind | Location |
|---|---|
| Classes | `{consumerGroupId}/{consumerModId}/trove/...` |
| Mixin configs | JAR root, named `{consumerModId}.trove-{moduleId}.mixins.json` with relocated `package` field |
| Assets | `assets/{consumerModId}/...` (the original `trove` namespace does not appear) |
| Lang | Merged into consumer's lang files; `${modId}` expanded; `trove.*` keys carried along as unreachable noise |
| `BundleInfo` | At `{consumerGroupId}/{consumerModId}/trove/gen/BundleInfo.class` with consumer values |
| Loader manifest | The consumer's own; Trove's is excluded |
| `PlatformServices` impl | Carried along as a relocated class with its `META-INF/services/` file rewritten |

### 14.4. Implicit contracts the library must honor

These are the assumptions the library must satisfy for the consumer-side pipeline to
work:

1. **The library is consumed as a binary.** No source files appear in the consumer's
   source set. No annotation processing happens on library source at consumer build
   time.
2. **The package `me.roundaround.trove` is the published package** but **not** the
   package present in the shipped consumer JAR. Library code must therefore not
   reflectively depend on its own package name.
3. **`${modId}` is the only honored token in lang files.** No other substitutions
   happen.
4. **Asset paths under `assets/trove/...` are rewritten at consumer JAR-assembly
   time.** Library code that wants to reference these paths at runtime uses
   `BundleInfo.MOD_ID`, never the literal `"trove"`.
5. **Mixin configs are discovered through the loader manifest.** A mixin config not
   listed in the manifest is silently dropped.
6. **The library learns the consumer mod's identity through `BundleInfo`.** No other
   indirection is supported — there is no plugin-generated `Constants` class to
   reference.

## 15. Standalone runnability

Each module under each loader is independently runnable as its own mod via the loader
toolchain's standard tasks:

- `./gradlew :core:fabric:runClient`
- `./gradlew :core:neoforge:runClient`
- `./gradlew :core:forge:runClient`

Standalone runnability is a hard requirement; Trove uses standalone runs as the
primary integration smoke test.

For a standalone run to work:

1. The loader subproject's manifest is valid, with `id: "trove-{moduleId}"` (or just
   `trove` for `core`) and the module's mixin configs in the loader's mixins array.
2. `BundleInfo`'s shipped defaults make standalone runs work without consumer-side
   bundling. The standalone-run harness regenerates `BundleInfo` with the harness's
   `LOADER` value (§13.4).
3. Lang files contain enough `trove.*` keys to render any standalone-only UI;
   `${modId}.*` keys remain unexpanded and dead in standalone mode (acceptable).
4. Asset references in code use `BundleInfo.MOD_ID`; standalone, this is `"trove"`,
   so identifiers resolve to `assets/trove/...` as expected.

The Allay plugin is **not** involved in standalone runs. If a standalone run requires
the plugin to produce something (e.g., an annotation-discovered entrypoint), that
something is also listed in the loader subproject's manifest — see §11.4 on the
double-listing rule.

## 16. Reusing code from roundalib

Trove inherits the API surface and substantive implementation of roundalib
([github.com/Roundaround/mc-fabric-roundalib](https://github.com/Roundaround/mc-fabric-roundalib)).
The original repository is the source of truth for *what each module does*; this spec
is the source of truth for *how Trove builds and ships*.

### 16.1. What to lift directly

Loader-neutral code that does not import Fabric APIs is ready to go with only a
package rename. Examples from roundalib that should land in `common` with minimal
change:

- `me.roundaround.roundalib.observables.*` → `me.roundaround.trove.observables.*`.
  Pure JVM.
- `me.roundaround.roundalib.config.*` (the schema and IO portions) →
  `me.roundaround.trove.config.*`. May reference `net.minecraft.*`; that's allowed
  in `common`.
- `me.roundaround.roundalib.util.*` → `me.roundaround.trove.util.*`. Most utilities,
  including `PathAccessor`, `LoggerOutputStream`, `BuiltinResourcePack`.
- GUI layout primitives and widgets that don't import Fabric APIs.

### 16.2. What to lift with a compatibility-layer rewrite

Code that imports `net.fabricmc.api.*` or `net.fabricmc.fabric.api.*` needs each
import resolved per §8:

- **Fabric API event holders** (roundalib's `MinecraftClientEvents`,
  `ResourceManagerEvents`, `ScreenInputEvent`). Lift the *shape* (the event types,
  the callback interfaces) into `common` and replace the Fabric `Event` /
  `EventFactory` types with Trove's own (§8.2). Add a `common` Mixin that fires the
  new event from inside the relevant vanilla code path.
- **`net.fabricmc.api.Environment`-gated classes.** Drop the annotation; gate runtime
  access through `Platform.get().isClient()` (§8.1).
- **`ModInitializer` / `ClientModInitializer`.** Move the `onInitialize` body into a
  `common` `init()` method; have each loader subproject's `Trove{Loader}Initializer`
  call it.
- **Fabric API networking.** Move channel registration through the
  `PlatformServices.networkChannels()` accessor (§8.1).

### 16.3. What to lift with manifest and resource changes

- **`fabric.mod.json`** lifts into the new `fabric` subproject of each module; mod ID
  changes from `roundalib` to `trove` (or `trove-{moduleId}`). The NeoForge and Forge
  equivalents are authored fresh.
- **Mixin configs** lift into each module's `common` resources, renamed from
  `roundalib-{moduleId}.mixins.json` to `trove-{moduleId}.mixins.json`. The `package`
  field changes to `me.roundaround.trove.mixin.*`.
- **Assets** lift from `assets/roundalib/...` to `assets/trove/...`.
- **Lang files** lift directly; the `${modId}` placeholder convention is unchanged.
  Replace any literal `roundalib.*` keys with `trove.*` keys.

### 16.4. What to discard

- **The custom Gradle plugin scaffolding** in roundalib's per-module
  `build.gradle.kts` (the `id("roundalib-gradle")` block and `configureForLibrary()`
  call). Trove uses the convention plugin family in §13 instead.
- **The `Constants`-class indirection** roundalib used to learn the consumer mod ID
  at runtime. Trove uses `BundleInfo` (§9).
- **`${modId}` substitution outside lang files** (roundalib's plugin used to expand
  it in arbitrary resources during extraction). Trove honors `${modId}` in lang
  files only; everything else uses `BundleInfo` lookups in code.
- **Defensive mixin config file name prefixing.** The Allay plugin renames at
  consumer build time; the library uses natural names.

### 16.5. Recommended bootstrap order

1. **Stand up the multi-loader project skeleton.** `settings.gradle.kts`, the
   four-plugin `buildSrc` convention plugin family, one module: `core` with all four
   subprojects.
2. **Wire up a minimal `core/common`** with `BundleInfo`, the `Platform` interface,
   and a no-op `Trove{Loader}Initializer` per loader subproject.
3. **Confirm the standalone harnesses work.** `:core:fabric:runClient`,
   `:core:neoforge:runClient`, `:core:forge:runClient` should each launch a
   vanilla-feeling client with the empty Trove core mod loaded.
4. **Confirm publishing.** `./gradlew publishToMavenLocal` should produce six
   well-formed artifacts under `me.roundaround.trove:trove-core-{loader}`.
5. **Bring up a minimal consumer mod** in a sibling repo that selects `core` through
   the Allay plugin and verify the bundled output (relocation, asset paths,
   `BundleInfo` replacement).
6. **Lift modules in dependency order:** `observables` (independent); then `gui`,
   `config`, `network` (depend on `core`); then `config-gui` (depends on `gui` +
   `config`).
7. **For each lifted module, work through §16.1–§16.3 file by file.** Start with the
   pure-JVM and Minecraft-only files (§16.1) to get the module compiling. Resolve
   Fabric-coupled files (§16.2) one at a time, choosing Strategy A or Strategy B per
   call site. Author the per-loader manifests last.
8. **At each module's milestone**, confirm standalone runs under all three loaders
   and a downstream consumer build under at least one loader.
