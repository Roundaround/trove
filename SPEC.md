# Trove — Specification

**Trove** is a shared Minecraft mod library — the successor to RoundaLib —
re-architected from scratch to target Minecraft 26.1+ across Fabric, NeoForge,
and Forge, to be built by the [Allay](../allay/SPEC.md) Gradle plugin, and to
be consumed by downstream mods as binary JARs (never as source). It carries
forward RoundaLib's feature surface (config management, observables, GUI
primitives, networking helpers, entrypoint sugar) but discards every Fabric-only
assumption baked into its API.

This document is the design contract for Trove: what its modules are, what
public surface each exposes, how the multi-loader split is organized, what its
build output looks like, and what guarantees it makes to consumer mods. It is
written so the library can be re-implemented end-to-end without losing fidelity
to the consumer-facing surface.

---

## 1. Goals and Non-Goals

### 1.1. Goals

- **Loader-agnostic public API.** Every type a downstream mod can `import` lives
  in a loader-neutral package and references only Mojang APIs and Trove-owned
  abstractions. Loader-specific glue (entrypoints, mixins, accessor mixins,
  manifest emission, event-bus adapters) lives in loader-specific subprojects
  that are linked into the published JAR but not exposed at the API layer.
- **First-class Fabric, NeoForge, and Forge support.** Trove publishes one
  binary JAR per `(module, loader)` pair across all three loaders. Downstream
  mods select exactly one loader's JAR per build. There is no shared
  cross-loader runtime; the loader-specific artifact is self-contained. The
  three loaders are co-equal targets in v1; none is a stretch goal.
- **Built by Allay.** Each published Trove module is an Allay project running
  in `configureForLibrary()` mode. Trove inherits Allay's game-artifact
  resolution, run-config generation, annotation-driven manifest emission,
  configuration-cache discipline, and Maven-publish wiring. Trove introduces
  no upstream toolchain plugin of its own and no Fabric Loom dependency
  (per Allay SPEC §1.1 — the rule is about plugin dependencies, not about
  reproducing the functionality those plugins provide; Allay reproduces it
  internally for every loader Trove targets).
- **Binary-JAR consumption only.** Downstream mods depend on Trove via
  Maven coordinates and pull the compiled artifact at build time. Trove never
  publishes a source-shaded or jar-in-jar bundle that requires extracting the
  library into the consumer's source set. The library's contract with consumers
  is the published binary plus its API headers — nothing else.
- **Per-consumer relocation at consumption time.** Allay's library-bundling
  pipeline (Allay SPEC §5.4, §5.9) relocates Trove's package into a per-consumer
  private namespace at the consumer's JAR-assembly time. Two mods bundling
  different Trove versions never collide in a shared JVM. Trove ships unrelocated
  binaries; relocation is owned by the consumer's Allay build.
- **Module granularity.** Seven modules — the loader-neutral `common`
  (TR-003), plus the original six (`core`, `observables`, `config`,
  `config-gui`, `gui`, `network`) — published independently so a consumer
  mod pulls only the modules it actually uses. After TR-017 only `core`
  publishes as per-loader JARs (its bootstrap content IS the
  loader-specific surface); the other six are loader-neutral (single JAR
  each). See §3 for the publication coord shape.
- **Configuration-cache compatible.** Inherited from Allay; Trove's build
  contributes no configuration-time I/O.

### 1.2. Non-Goals

- **Trove does not target Minecraft versions older than 26.1.** 26.1 is the
  cutoff because it is the first version whose runtime classes ship
  deobfuscated; Trove supports **no obfuscated Minecraft versions**. Mappings,
  intermediary publication, remap tasks, and access-widener generation are all
  out of scope for the same reason they are absent from Allay (Allay SPEC §
  "Target game version: Minecraft 26.1+"). A re-implementation must not
  reintroduce any of these to broaden version coverage.
- **Trove does not provide a "common" runtime artifact** for mods to depend on
  and then pick a loader at runtime. Each loader's artifact is a complete unit;
  the cross-loader sharing is a build-time source-merge, not a published
  contract.
- **Trove does not vendor loaders beyond Fabric, NeoForge, and Forge.** All
  three of those are first-class v1 targets; any further loader is out of
  scope.
- **Trove does not expose loader-internal types in its public API.** No
  `net.fabricmc.*` import, no `net.neoforged.*` import, no
  `net.minecraftforge.*` import, no `EnvType`/`Dist`/event-bus type appears on
  a public method signature, return type, or field type. Consumer mods that
  depend on Trove never need to import a loader's API to use Trove.
- **Trove does not host a Maven repository or a CI pipeline of its own.** It
  publishes to the same shared Maven that Allay defaults to. CI choices are
  outside this spec.

### 1.3. Renaming notes (RoundaLib → Trove)

- **Group:** `me.roundaround` (unchanged).
- **Library identifier:** `trove` replaces `roundalib` everywhere it surfaces:
  Java package root, asset namespace, Maven artifact ID prefix, Allay
  bundle-configuration name, and the contract class location.
- **Java root package:** `me.roundaround.trove`.
- **Asset namespace:** `assets/trove/…` for Trove-shipped textures, lang, etc.
  When bundled by a consumer, Allay rewrites this to `assets/{modId}/…` per
  Allay SPEC §5.4 step 4 and §5.9.
- **Mixin config rename:** `trove.mixins.json`, `trove-{module}.mixins.json`.
  When bundled by a consumer, Allay rewrites these to `{modId}.{name}.mixins.json`
  per Allay SPEC §5.4 step 5.

---

## 2. Architectural Commitments

These rules override every other section. A re-implementation that violates
either is a regression.

1. **No loader types in the public API.** Public classes, methods, fields, and
   annotations may reference only:
   - Mojang's own `net.minecraft.*` and `com.mojang.*` types.
   - JDK types and `org.jetbrains.annotations.*`.
   - Trove's own types (in `me.roundaround.trove.*`).
   - Allay-defined annotations on the consumer-facing API JAR (e.g.
     `@Entrypoint`, `@MixinEnv`, `@InjectedInterface` from Allay SPEC §7).
   Loader-specific types — `net.fabricmc.api.ModInitializer`, Fabric's
   `Event<T>`, NeoForge's `IEventBus`, Forge's `@Mod`/`IEventBus`/event-bus
   types, `EnvType`, `Dist`, and so on — are confined to the `:fabric:` /
   `:neoforge:` / `:forge:` source sets and never leak through the public API.
   Loader-side glue translates between Trove's neutral API and the loader's
   runtime conventions.

2. **No source extraction at consume time.** Trove is consumed as published
   binary artifacts. Allay's library-bundling pipeline (Allay SPEC §5.4) reads
   the binary JAR off the `troveBundle` configuration, scans its compiled
   bytecode, merges its lang and mixin-config resources at JAR-assembly time,
   and relocates its package via Shadow. There is no copy-into-source-set,
   no template substitution at extraction time, no source jar embedded in
   the binary, and no code generator that emits Trove sources into the consumer
   tree. The lone exception is Allay's auto-generated `BundleInfo` contract
   class, which is generated *into the consumer's source set* in Trove's
   namespace so Shadow's relocation rewrites it together with library code
   (Allay SPEC §5.4 step 2). The contract class location is
   `me.roundaround.trove.gen.BundleInfo`.

---

## 3. Multi-Loader Architecture

Trove publishes a mix of **loader-neutral** and **per-loader** JARs. A module
publishes per-loader (one JAR per Fabric / NeoForge / Forge) when its
implementation genuinely differs by loader — loader-side bootstrap code, mixin
classes, per-loader event bridges. A module publishes loader-neutral (one
JAR, period) when its bytecode is identical across loaders AND it has no
transitive dep on a per-loader Trove module.

### 3.1. Repository layout

```
trove/
  settings.gradle.kts            # registers all subprojects
  build.gradle.kts               # root convention, no Allay applied here
  gradle.properties              # group_id, library version, MC version, loader versions
  modules/
    common/                      # NEW — loader-neutral cross-cutting surface (TR-003)
      build.gradle.kts           # applies me.roundaround.allay, configureForLoaderNeutralLibrary()
      src/main/java/…            # Env, Trove, LoggerOutputStream, PathAccessor interface,
                                 #   event interfaces, BundleInfo stub
      src/main/resources/…
    {loader-neutral-module}/     # observables, network, config, gui, config-gui, datagen
      build.gradle.kts           # applies me.roundaround.allay, configureForLoaderNeutralLibrary()
      src/main/java/…            # the module's source — no fabric/neoforge/forge subdirs
      src/main/resources/…       # gui ships trove-gui.mixins.json at the JAR root;
                                 #   no per-loader manifests / interface_injection sidecars
    core/, gametest/             # the per-loader modules (core: bootstrap; gametest: TR-026 test mod)
      common/                    # per-module loader-agnostic source merged into each loader
        src/main/java/…
        src/main/resources/…
      fabric/
        build.gradle.kts         # applies me.roundaround.allay, configureForLibrary()
        gradle.properties        # loader=fabric, loader_version
        src/main/java/…          # Fabric-specific glue (entrypoints, mixin classes, FMJ)
        src/main/resources/…
      neoforge/
        build.gradle.kts         # applies me.roundaround.allay, configureForLibrary()
        gradle.properties        # loader=neoforge, loader_version
        src/main/java/…          # NeoForge-specific glue
        src/main/resources/…
      forge/
        build.gradle.kts         # applies me.roundaround.allay, configureForLibrary()
        gradle.properties        # loader=forge, loader_version
        src/main/java/…          # Forge-specific glue
        src/main/resources/…     # META-INF/mods.toml
```

Two scales of "common" coexist intentionally:

- **`modules/common/`** is the workspace-wide loader-neutral module — a single
  Gradle subproject (`:trove-common`) publishing a single JAR. Contents are
  the cross-cutting surface every other module references but no loader binds
  to (interfaces, enums, utility helpers, stub generated-code contracts).
- **`modules/core/common/`** (after TR-017 the only remaining instance of this
  pattern) is a per-module source directory whose Java + resources are wired
  into each loader subproject via `sourceSets.main.java.srcDir(…)`. It is
  **not** itself a Gradle project.

The two share a word but operate at different scales — the workspace `common`
is a published artifact; the per-module `common` is a source-merge convention.

The subprojects after TR-003 + TR-017 (plus the later loader-neutral `datagen`
and `gametest` modules) are:

- **Loader-neutral (one JAR each):** `common`, `observables`, `network`,
  `config`, `gui`, `config-gui`, `datagen`.
- **Per-loader (three JARs each):** `core` and `gametest`.

The **`gametest`** module (TR-024, made per-loader by TR-026) is the runtime
counterpart to Allay's game-test build infra (Allay SPEC §5.22). It provides the
client-test driver (`ClientTestContext` — a dedicated test thread marshaling onto
the render thread via `Minecraft#execute`, with tick/condition/screen waits built
on `ClientLifecycle.onTick`; `ClientWorld` — look / move / mine / place / glide /
command / stat-assert helpers; `TestWorldBuilder` — brings a world up itself,
creating a fresh, flat, cheats-enabled single-player world headlessly via
`WorldOpenFlows#createFreshLevel` (the "Create New World" flow), so the harness is
hermetic — no maintainer-seeded `run/saves/` world or quick-play launch arg needed;
`clickButton(index|label)`),
the `ClientTest` contract + `ClientTestRunner` (runs the discovered tests on
the test thread, writes JUnit-XML, exits with a pass/fail code), and the headless
`ServerTestRunner` + `TroveGameTestHelper` over vanilla's `GameTestServer`. Those
runner/driver classes are loader-neutral and live in the non-subproject
`modules/gametest/common/` tree, srcDir'd into each loader JAR.

`gametest` is **per-loader (TR-026)** because the harness must be a real,
loader-discoverable, self-starting test mod: under Allay's Option-B uniform shaded
dev/test runs the consumer + bundled Trove run **relocated** on every loader, so
the old reflective hop into an unrelocated launcher cannot resolve. Each
`trove-{loader}-gametest` carries a hand-authored manifest (`fabric.mod.json` /
`neoforge.mods.toml` / `mods.toml`, modId `trovegametest`) + a thin loader
entrypoint (Fabric `ModInitializer`; NeoForge/Forge `@Mod`) that calls
`GameTestLauncher.bootstrap()` at mod construction. `bootstrap()` self-guards on
`-Dtrove.gametest.run` (idempotent), so the mod is inert on a plain dev run.
`trove-common` is a **`compileOnly`** dep — never re-bundled into the test jar; the
consumer's relocated bundle provides it at runtime. The reflective
`GameTestBootstrap` (formerly in `trove-common`, called from all three `core`
entrypoints) is **deleted**. Consumers declare `trove-{loader}-gametest` on
`gametestImplementation`, never `libBundle`, so it never ships in the consumer's
mod jar (Allay relocates it into a separate test-only jar). A small
`ServerLifecycle` surface in `trove-common` (wired in all three `core` loaders)
gives the server runner a "server started" trigger.

### 3.2. Why a workspace-wide `common` artifact (and not per-module common JARs)

The TR-003 audit (see workspace TASKS.md history) considered three shapes:

1. **Status quo**: every module publishes one JAR per loader (18 total). Most
   modules' loader subprojects compile bytecode-identical content; the loader
   axis exists for coordinate-uniqueness only.
2. **Per-module common artifacts** (`trove-common-{module}`, one extra JAR per
   module). Rejected: each per-module common artifact would still need a
   per-loader pair for the loader glue, doubling Allay's resolution graph
   without reducing the count.
3. **Workspace-wide common artifact + collapse where the bytecode-identical
   loader subprojects can collapse** (chosen). One `trove-common` JAR holds
   the cross-cutting loader-neutral surface (`Env`, `Trove`, `PathAccessor`
   interface, event interfaces, `LoggerOutputStream`, `BundleInfo` stub).
   Every module that has no loader-specific code collapses to a single JAR
   regardless of its mixin / interface-injection footprint — TR-017 made
   Allay discover mixin configs by JAR-root glob when there's no loader
   manifest, and the bytecode scanner's bytecode scanner reads `@InjectedInterface`
   annotations directly from the published classes, so neither pipeline
   requires per-loader sidecars. Only `core` stays per-loader because its
   content IS the loader-specific bootstrap (entrypoints, mixins,
   `PathAccessor` implementations, event bridges).

The chosen shape requires Allay-side support for a loader-neutral library
mode — see Allay SPEC §4.5 (`configureForLoaderNeutralLibrary()`). Library
mode otherwise still applies: `populateModResources` / `Constants` gen /
shading all disabled, hand-authored mixin configs where present (shipped at
the JAR root in loader-neutral mode, in `src/main/resources/` in per-loader
mode).

### 3.3. Publication coordinates

Loader-neutral modules publish as:

```
me.roundaround:trove-{module}:{mod_version}+{minecraft_version}
```

For example:

- `me.roundaround:trove-common:1.0.0+26.1`
- `me.roundaround:trove-observables:1.0.0+26.1`
- `me.roundaround:trove-network:1.0.0+26.1`
- `me.roundaround:trove-config:1.0.0+26.1`
- `me.roundaround:trove-gui:1.0.0+26.1`
- `me.roundaround:trove-config-gui:1.0.0+26.1`

Per-loader modules publish as:

```
me.roundaround:trove-{loader}-{module}:{mod_version}+{minecraft_version}
```

After TR-017 + TR-026 the per-loader modules are `core` and `gametest`:

- `me.roundaround:trove-{fabric,neoforge,forge}-core:1.0.0+26.1`
- `me.roundaround:trove-{fabric,neoforge,forge}-gametest:1.0.0+26.1`

The `mod_version` and `minecraft_version` segments come from
`gradle.properties` per Allay's full-version composition rule (Allay SPEC §5.1).

After TR-003 + TR-017 (+ the later `datagen` module + TR-026's `gametest` move)
the publication graph carries **13 JARs** (7 loader-neutral modules + 2 per-loader
modules × 3 loaders = 13). In addition to those, each release publishes a **Bill of
Materials** artifact:

```
me.roundaround:trove-bom:{mod_version}+{minecraft_version}
```

The BOM's `<dependencyManagement>` block pins every `(loader, module)` pair at
the same release version. Allay's library DSL turns the consumer's
`library.version` into a `platform(...)` dependency on this BOM (Allay SPEC
§4.1 / §5.4), so consumers writing `troveBundle("me.roundaround:trove-config-gui")`
in their `dependencies { … }` block don't need to repeat the version per
module dep. The BOM is a generated POM-only artifact — no JAR — produced by
the Trove root build and published alongside the module artifacts.

### 3.4. Inter-module dependencies

The dependency graph after the TR-003 + TR-017 refactor:

```
common       → (no Trove deps)
observables  → (no Trove deps)
network      → (no Trove deps)
core         → common                                  (per-loader)
gui          → common                                  (loader-neutral)
config       → common, observables                     (loader-neutral)
config-gui   → common, config, gui, observables        (loader-neutral)
datagen      → common                                  (loader-neutral)
gametest     → common (compileOnly — not bundled)      (per-loader)
```

`common` replaces the role `core` used to play as the "everyone-depends-on-me"
substrate. The cross-cutting loader-neutral surface (interfaces, enums,
utility helpers) moved out of `core/common/` into the new `:trove-common`
subproject; `core` retains only its per-loader bootstrap (entrypoints, mixin
classes, `PathAccessor` implementations, event bridges) and now depends on
`:trove-common` for the surface it bootstraps. `config`, `gui`, and
`config-gui` reach for `:trove-common` directly without dragging in `core`'s
per-loader bootstrap — that's what lets all three publish as loader-neutral
artifacts.

`core` is the one transitive dep edge that does NOT flow through Trove's POMs
into the consumer's resolution closure. The runtime bootstrap (installing
`PathAccessor.get()` / `Env.current()` / event dispatch) only meaningfully
happens when `core` is included in the consumer's `libBundle`, so the consumer
declares `me.roundaround:trove-{loader}-core` explicitly alongside whichever
loader-neutral facets they want bundled. Without `core`,
`PathAccessor.get()` / `Env.current()` calls would throw
`IllegalStateException` at runtime.

This graph lives in **the published POMs**, not in any consumer-side data
structure. Two scope rules are load-bearing for the binary-bundling contract
to work:

1. **Inter-module deps via `api(...)`.** In each loader's subproject, an
   upstream Trove module is declared as `api(project(":${loader}:${module}"))`
   so the dependency lands in the published POM as compile-scope. Gradle then
   resolves the closure transitively for any consumer who depends on a single
   downstream module — a consumer that puts
   `troveBundle("me.roundaround:trove-config-gui")` on its `troveBundle`
   configuration (Allay SPEC §5.4) automatically pulls
   `trove-config`, `trove-gui`, and `trove-observables` (and via `trove-config`,
   `trove-core`) from their POMs. Allay does **not** mirror this graph; the
   consumer's `troveBundle` configuration is `transitive = true` and Gradle
   walks the POMs.
2. **Loader / game / shared-mixin deps via `compileOnly(...)`.** Per-loader
   Trove modules compile against the active loader (Fabric Loader, NeoForge,
   Forge), the Mojang game JARs, Sponge-mixin, ASM, and the rest of Allay's
   compile-classpath ammunition. Loader-neutral Trove modules compile against
   a smaller subset — the Mojang game JAR + Sponge-mixin only (no loader-
   specific deps), or no Mojang at all in the case of `common` and
   `observables`. None of those belong in Trove's published POMs — the
   consumer mod brings its own copy of each via Allay's standard configurators
   (CompilationConfigurator). Declaring them as `compileOnly` keeps them off
   the POM and out of the consumer's `libBundle` resolution closure. With
   `java-library` / `maven-publish` defaults, `compileOnly` is the right
   scope for "compile against this but don't ship a transitive dep on it";
   Trove SHOULD NOT use `implementation` for these, since Gradle's default
   `runtime`-scope mapping would still leak them into the POM.

If either rule is violated, the consumer's `libBundle` resolution either
under-resolves (missing inter-module deps if `implementation` is used in
place of `api`) or over-resolves (loader / game JARs flowing onto `libBundle`
if `implementation`/`api` is used in place of `compileOnly`). Both are
architecturally observable in the published POMs and the root
`checkPomHygiene` task reads the POMs back out and validates the scope split.

Consumer-side artifact selection is by explicit per-loader spelling: per-loader
Trove coords are spelled with the matching loader segment in each loader
subproject's `build.gradle.kts`; loader-neutral Trove coords are spelled once
without a loader segment. There is no DSL flag or substitution rule that
synthesizes the loader segment —the legacy DSL was retired that path.

### 3.5. Single-loader-per-build invariant

A consumer mod targets exactly one loader per Gradle build. Allay's
one-project-one-loader rule (Allay SPEC §1.2, "multi-loader cross-compilation
is not in scope") propagates: the consumer's Allay configuration declares its
loader, and Allay resolves Trove's matching per-loader artifacts for the
modules that publish per-loader. Mixing `trove-fabric-*`, `trove-neoforge-*`,
and `trove-forge-*` in the same build is unsupported and should fail loudly.

Loader-neutral modules (`common`, `observables`, `network`, `config`, `gui`,
`config-gui`) are spelled once per consumer build without a loader axis —
the single artifact is consumable from any of the three loaders. After
TR-017 only `core` has a loader axis to pin a per-build choice against; any
consumer build mixing `trove-fabric-core` AND `trove-neoforge-core` AND
`trove-forge-core` is broken regardless of which loader-neutral modules
are alongside.

---

## 4. Build with Allay

Trove subprojects come in two flavors after TR-003: **per-loader subprojects**
running in Allay's `configureForLibrary()` mode, and **loader-neutral
subprojects** running in Allay's `configureForLoaderNeutralLibrary()` mode
(Allay SPEC §4.5). Both flavors share the library-mode disabling rules:

- `populateModResources` is disabled. Per-loader Trove modules author their
  `fabric.mod.json` / `neoforge.mods.toml` / `META-INF/mods.toml` and their
  mixin config files by hand, in `src/main/resources/`. Loader-neutral
  modules don't ship a loader manifest at all — they can't be loaded
  standalone as a Fabric / NeoForge / Forge mod by design.
- `Constants` generation is disabled. Trove modules don't bake their identity
  into a generated class; they reference `me.roundaround.trove.gen.BundleInfo`
  at runtime, which the *consumer's* Allay build generates against the consumer
  mod's identity (Allay SPEC §5.4 step 2).
- The relocating shadow JAR is disabled. Trove publishes a normal JAR; consumers
  do the relocation in their own builds.

The flavors differ in their loader-axis behavior:

- **Per-loader mode** (`configureForLibrary()`): the subproject's
  `gradle.properties` carries `loader=fabric|neoforge|forge` plus
  `loader_version=…`. Allay resolves the matching loader artifact, the
  Mojang game JARs in their loader-appropriate variant, and a per-loader
  mixin classpath. The published JAR's coord includes the loader segment:
  `me.roundaround:trove-{loader}-{module}`.
- **Loader-neutral mode** (`configureForLoaderNeutralLibrary()`): the
  subproject has no `loader` property. Allay skips loader-artifact
  resolution + per-loader manifest emission + run-config generation. The
  Mojang game JAR is still resolved on `compileOnly` if the subproject
  references any `net.minecraft.*` / `com.mojang.*` types (config, network);
  it's skipped entirely for subprojects with no Mojang imports (common,
  observables). The published JAR's coord has no loader segment:
  `me.roundaround:trove-{module}`.

Annotation processing (`processAnnotations`, Allay SPEC §5.6) runs on both
flavors. Trove's own sources use `@MixinEnv`, `@InjectedInterface`, and the
loader's `@Mixin` annotation, and Allay scans them at the consumer's build
to merge them into the consumer's manifest. This is fundamental to the
binary-JAR consumption model — the bundled Trove JAR contributes its mixin
set to the consumer mod's loader without needing to be a separately-loaded
mod.

### 4.1. Per-subproject `build.gradle.kts`

**Per-loader module** (`modules/{module}/{loader}/build.gradle.kts`) looks like:

```kotlin
plugins {
  id("me.roundaround.allay") version "x.y.z"
}

allay {
  configureForLibrary()
}

sourceSets.main.get().java.srcDir(layout.projectDirectory.dir("../common/src/main/java"))
sourceSets.main.get().resources.srcDir(layout.projectDirectory.dir("../common/src/main/resources"))

dependencies {
  // declared per-module — see §5
}
```

**Loader-neutral module** (`modules/{module}/build.gradle.kts`, with no
per-loader subdirs) looks like:

```kotlin
plugins {
  id("me.roundaround.allay") version "x.y.z"
}

allay {
  configureForLoaderNeutralLibrary()
}

dependencies {
  // declared per-module — see §5
}
```

The loader-neutral form has no source-merge step (the module's source is
just `src/main/java/…` directly under the module dir, not under a `common/`
subdir) and no `loader=…` property in its `gradle.properties`.

There is **no** Loom plugin, no Architectury plugin, no fabric-loom, no
ForgeGradle/NeoGradle. Allay alone provides the toolchain.

### 4.2. Properties

**Per-loader subprojects** carry in `gradle.properties`:

| Property | Value |
|---|---|
| `group_id` | `me.roundaround` |
| `mod_id` | `trove-{loader}-{module}` |
| `mod_version` | the Trove version (shared across modules and loaders) |
| `minecraft_version` | `26.1` (or higher) |
| `loader` | `fabric` / `neoforge` / `forge` |
| `loader_version` | per-loader |

**Loader-neutral subprojects** carry the same except:

| Property | Value |
|---|---|
| `mod_id` | `trove-{module}` (no loader segment) |
| `loader` | **omitted** — the loader-neutral library mode is what tells Allay there's no axis |
| `loader_version` | **omitted** — no loader to pin |

The root `gradle.properties` carries the shared `group_id`, `mod_version`, and
`minecraft_version`; each subproject inherits these and overrides `mod_id`
(and the loader-specific keys where applicable) locally.

### 4.3. Annotations directory

Trove uses Allay's published API jar (Allay SPEC §7) for its own annotations.
The `me.roundaround.trove.*` namespace introduces no new annotations of its
own; mixin-environment overrides use Allay's `@MixinEnv`, interface injection
uses Allay's `@InjectedInterface`, and entrypoint discovery uses Allay's
`@Entrypoint`. This keeps the consumer's mental model uniform — one annotation
set across the consumer's own mod code and across Trove's bundled bytecode.

### 4.4. Loader manifests authored in-tree

Because library mode disables `populateModResources`, per-loader subprojects
author their loader manifests by hand:

- **Fabric subprojects** ship a hand-authored `fabric.mod.json` at
  `modules/{module}/fabric/src/main/resources/fabric.mod.json` declaring
  the mod's `id`, dependencies (loader, MC), and the mixin config files
  it ships. Trove's Fabric loader-glue code lives under
  `me.roundaround.trove.fabric.*`.
- **NeoForge subprojects** ship a `META-INF/neoforge.mods.toml` (or whichever
  manifest filename current NeoForge 26.1+ uses) declaring the same. NeoForge
  loader-glue code lives under `me.roundaround.trove.neoforge.*`.
- **Forge subprojects** ship a `META-INF/mods.toml` declaring the same.
  Forge loader-glue code lives under `me.roundaround.trove.forge.*`. Forge
  26.1+'s API has converged toward NeoForge's (`@Mod`-annotated entrypoint
  with the `(IEventBus modBus, ModContainer container)` constructor shape,
  TOML manifest, `DeferredRegister` registration pattern), so the Forge
  glue mirrors the NeoForge glue's structure under the
  `net.minecraftforge.*` package set.

All three per-loader manifests reference Trove's mod ID (`trove-{loader}-{module}`)
— but in the *consumer's* bundled output, the manifest is excluded entirely
(Allay SPEC §5.4 step 5 / §5.9: library FMJs are not folded into the consumer
FMJ; the library is not a separately-loaded mod). The hand-authored manifest
exists only so Trove's per-loader modules can be loaded standalone for
development and integration testing.

**Loader-neutral subprojects ship no loader manifest.** They can't be loaded
standalone as a Fabric / NeoForge / Forge mod (there's no FMJ / TOML for any
loader to discover) — by design. Their content is only meaningful when bundled
into a consumer mod via Allay's library mode, where the consumer's own
manifest carries the loader-side wiring.

---

## 5. Modules

Each module section below lists: the module's purpose, its public API surface
(as it must appear at `me.roundaround.trove.*`), the loader-side concerns each
loader subproject must implement to honor that surface, and any inter-module
dependencies. Implementation details inside the package — concrete classes,
helpers — are not enumerated here unless they form part of the public API.

Sections marked **loader-neutral** publish a single JAR; sections marked
**per-loader** publish three JARs (one per Fabric / NeoForge / Forge).

### 5.0. `common` (loader-neutral)

**Purpose:** Cross-cutting loader-neutral surface used by every other module.
The boundary between `common` and `core` is intentional: `common` holds the
abstractions every consumer can call without thinking about loaders; `core`
holds the per-loader code that bootstraps those abstractions at mod-init time.

**Public API (`me.roundaround.trove.*`):**

- `Trove` — module-level entry holding the shared `Logger` and version
  constants pulled from the consumer's auto-generated `BundleInfo`.
- `util.PathAccessor` — abstraction over the runtime's game-dir / config-dir
  resolution. Public methods take a string path and return a `Path` resolved
  against the runtime root. The implementation is provided per loader by
  `core` and registered at loader bootstrap time via a
  `PathAccessor.bootstrap(impl)` call from the loader subproject; consumer
  mods never call `bootstrap` directly.
- `util.LoggerOutputStream` — `OutputStream` adapter that forwards lines to
  a given `Logger` at a given level. Loader-neutral by construction.
- `env.Env` — enum `{ CLIENT, SERVER }` with a single accessor
  `Env.current()`. Loader-side glue in `core` populates the value at
  bootstrap. Replaces every `EnvType`/`Dist` reference in legacy RoundaLib.
- `event.ClientLifecycle`, `event.ScreenInput`, `event.Subscription` — the
  loader-neutral event interfaces. Backed by loader-side adapters in `core`
  that bind them to each loader's native event mechanism. Consumer mods see
  only the loader-neutral subscribe/dispatch surface.
- `gen.BundleInfo` — stub that a consumer's Allay build replaces with a
  generated implementation carrying the consumer mod's identity (Allay SPEC
  §5.4 step 2). The stub exists only so `common` compiles standalone; Shadow
  excludes it from the consumer-bundled output.

**Loader-side concerns:** none. The module is pure loader-neutral surface;
all loader bootstrap lives in `core` (§5.1).

**Dependencies:** none on other Trove modules. No `net.minecraft.*` or
`com.mojang.*` imports either — `common` is the only module in Trove that
compiles without Mojang on the classpath.

### 5.1. `core` (per-loader)

**Purpose:** Per-loader bootstrap for the loader-neutral abstractions in
`common`. After TR-003 this module is pure glue — entrypoints, mixin classes,
loader-side implementations of `common`'s interfaces, event bridges.

**Public API:** none of `core`'s code is consumer-facing. Consumers reach for
`common`'s interfaces; `core` provides the loader-side implementations and
registers them at mod-init time via `bootstrap(...)` calls.

**Loader-side concerns:**

- **Fabric:** a `ModInitializer` (`TroveFabricEntrypoint`) that calls
  `PathAccessor.bootstrap(...)`, `Env.bootstrap(...)`, and registers the
  `ClientLifecycle`/`ScreenInput` adapters. Mixins as needed for `Screen`
  input hooks. `fabric.mod.json` declares its entrypoint.
- **NeoForge:** equivalent `@Mod`-annotated entry (`TroveNeoForgeMod`) doing
  the same registration, using NeoForge's event bus
  (`NeoForgeEventBridge`). Mixins as needed for screen hooks.
- **Forge:** equivalent `@Mod`-annotated entry (`TroveForgeMod`) under
  `net.minecraftforge.fml.common.Mod`, with Forge's `IEventBus`/`ModContainer`
  constructor shape; structurally near-identical to the NeoForge glue
  (`ForgeEventBridge`). Mixins as needed for screen hooks.
  `META-INF/mods.toml` declares the mod ID.

**Dependencies:** `common` (for the interfaces being bootstrapped).

### 5.2. `observables` (loader-neutral)

**Purpose:** Reactive observable/subject/computed primitives, used by `config`
and `config-gui` for change propagation.

**Public API:**

- `observable.Observable<T>` — read-only reactive value.
- `observable.Subject<T>` — read/write reactive value (`Observable<T>` extension).
- `observable.Computed<T>` — derived observable.
- `observable.Subscription` — handle returned by `subscribe(...)` for unsubscribe.
- `observable.Mapper`, `observable.Tuple` — helper types for combining
  observables.

**Loader-side concerns:** none. The module is pure Java with no Mojang or
loader references — the only Trove module besides `common` whose source
compiles without Mojang on the classpath. Publishes a single loader-neutral
JAR (TR-003).

**Dependencies:** none.

### 5.3. `config` (loader-neutral)

**Purpose:** Strongly-typed config option model, file-backed stores
(game-scoped and world-scoped), serialization (JSON, JSONC, Properties, YAML,
TOML), pending/saved-value listeners.

**Public API:**

- `config.option.ConfigOption<T>` and concrete subclasses:
  `BooleanConfigOption`, `IntConfigOption`, `FloatConfigOption`,
  `StringConfigOption`, `EnumConfigOption<E>`, `PositionConfigOption`,
  `StringListConfigOption`.
- `config.value.*` — value types used by options: `Position`, `Difficulty`,
  `GameType`, `GuiTheme`, `GuiAlignment`, `GuiAlignmentWithCenter`, `EnumValue`.
- `config.manage.ModConfig` and `ModConfigImpl` — the consumer-facing mod
  config root. Holds a `ConfigStore`, a list of options, and the listener wiring.
- `config.manage.store.ConfigStore` and concrete stores:
  `FileBackedConfigStore`, `ReadOnlyFileStore`, `GameScopedFileStore`,
  `WorldScopedFileStore`.
- `config.io.ConfigSerializer` and concrete serializers:
  `JsoncSerializer`, `PropertiesSerializer`, `YamlSerializer`, `TomlSerializer`.
- `config.io.ConfigDoc` — schema/doc emission.
- `config.panic.Panic` and concrete panics: `IllegalStatePanic`,
  `IllegalArgumentPanic`. The library uses these instead of throwing raw
  unchecked exceptions, so a consumer can install a panic handler.
- `config.PendingValueListener`, `config.SavedValueListener`, `config.ConfigPath`,
  `config.ConnectedWorldContext`.

**Loader-side concerns:** none. `config`'s own code is loader-neutral —
serialization, store implementations, and option types reference only
`net.minecraft.*` value types (`Difficulty`, `GameType`, etc.) plus
`common`'s loader-neutral interfaces. The connected-world / server-lifecycle
event subscriptions that drive `ConnectedWorldContext` and
`WorldScopedFileStore` are dispatched through `common`'s
`event.ClientLifecycle` interface — loader-side bridge code in `core`
fans those events out from the loader's native bus, so `config` itself
never imports a loader-specific event type. Publishes a single
loader-neutral JAR (TR-003).

`config` calls `me.roundaround.trove.util.PathAccessor` (from `common`)
to resolve the config-dir; `core`'s per-loader bootstrap is responsible
for installing the implementation. `config` never references `core`
directly — its dep edge points at `common`.

**Dependencies:** `common`, `observables`.

### 5.4. `gui` (loader-neutral)

**Purpose:** GUI primitives: layout containers, widget building blocks,
icon/texture sprites, drawable widget bases, screen scaffolding.

**Public API:**

- `client.gui.layout.*` — `LayoutHook`, `LayoutHookWithParent`,
  `SizableLayoutWidget`, `WrapperLayoutWidget`, `NonPositioningLayoutWidget`,
  `FillerWidget`. Plus subpackages:
  - `linear.LinearLayoutWidget`, `LinearLayoutCellConfigurator` —
    horizontal/vertical layout.
  - `screen.ThreeSectionLayoutWidget` — header/body/footer screen layout.
- `client.gui.widget.*` — concrete widgets: `IntSliderWidget`,
  `FloatSliderWidget`, `IconButtonWidget`, `GridWidget`,
  `ToggleWidget`, `ParentElementEntryListWidget`, `EmptyWidget`,
  `FlowListWidget`, `NarratableEntryListWidget`, `TooltipWidget`,
  `SpriteWidget`, `ImageButtonWidget`, `LoadingButtonWidget`,
  `VersionStamp`. Plus `widget.drawable.*`: `HorizontalLineWidget`,
  `LabelWidget`, `DrawableWidget`, `FrameWidget`, `CrosshairWidget`.
- `client.gui.scaffold.*` — `BaseScreen`, `ScreenParent`. Distinct package
  from `config-gui`'s `client.gui.screen.*` so the two modules don't
  split-export the same package; Forge's JPMS module-resolution layer rejects
  split packages across automatic modules at launch.
- `client.gui.icon.*` — `Icon`, `BuiltinIcon` (the suite of bundled
  `assets/trove/textures/gui/sprites/icon/trove/*.png` icons), `CustomIcon`.
- `client.gui.texture.*` — `SpriteContents` factories for runtime-built
  sprites: `BasicTextureSprite` (load a single texture asset as a
  `SpriteContents` without atlas registration), `LoadingSprite`
  (generate a 2-frame animated placeholder while a real texture is in
  flight), `VanillaIconSprite` (decode the `pack.png` of a server-resource
  pack profile into a `SpriteContents`).
- `client.gui.util.*` — `Alignment`, `Axis`, `Coords`, `Dimensions`, `FloatRect`,
  `FourSided`, `GuiUtil`, `IntRect`, `Spacing`.
- `client.gui.render.state.*` — render-state types like
  `HorizontalColoredQuadGuiElementRenderState`.

**Loader-side concerns:**

- **Fabric:** a `GuiGraphicsExtractorAccessor` mixin (or its 26.1+ equivalent)
  exposing `ScissorStack` so widget code can manipulate the scissor state.
  Class-tweaker / accessor declaration as needed (the legacy
  `roundalib-gui.classtweaker` exposing `GuiGraphicsExtractor$ScissorStack`
  carries over verbatim).
- **NeoForge:** equivalent accessor mixin for NeoForge's analogous internal
  state.
- **Forge:** equivalent accessor mixin for Forge's analogous internal state.
  Note that the SpongePowered Mixin runtime is loader-neutral, so in
  practice the same accessor mixin can be registered from all three
  loaders' mixin configs targeting the same Mojang class — see the
  current `gui` module which does exactly this (`GuiGraphicsExtractorAccessor`
  lives in `common/`).

The public widget API references only `net.minecraft.client.gui.*`. The
accessor mixin lives in `me.roundaround.trove.{loader}.mixin.*` (or in
`common/` when the bytecode is loader-neutral) and is invoked internally by
`GuiUtil` (or similar) — never by consumer mods.

**Dependencies:** `common`. `gui` does not depend on `core`/`observables`
— it reaches for `common`'s loader-neutral interfaces directly.

**TR-017 collapse:** `gui` publishes a single loader-neutral JAR despite
shipping an accessor mixin (`GuiGraphicsExtractorAccessor`) and an
injected interface (`LayoutElementExt`). Two Allay-side pieces make that
work:

1. **Manifest-free mixin discovery** (LibraryMixinExtractor TR-017 path).
   `gui` ships `trove-gui.mixins.json` at the JAR root with no loader
   manifest pointing at it. At consumer build time Allay's
   `LibraryMixinExtractor` globs `*.mixins.json` at the JAR root,
   rewrites the `package` field per the consumer's relocation, and adds
   the renamed file to the consumer's loader manifest. The mixin config
   itself is SpongePowered Mixin JSON, which is loader-agnostic — same
   format Fabric / NeoForge / Forge all consume.
2. **Bytecode-derived interface injections** The
   `@InjectedInterface` annotation on `LayoutElementExt` lives on the
   published JAR's class bytecode. the bytecode scanner's scanner reads it directly
   and writes the loader-appropriate sidecar
   (`loom:injected_interfaces` inline in `fabric.mod.json`,
   `META-INF/interface_injections.json` for NeoForge / Forge) at the
   consumer's build. The library JAR ships no sidecar of its own.

**** the pre-design also carried a redundant
`AbstractWidgetMixin implements LayoutElementExt` mixin that injected the
same interface via SpongePowered Mixin. Both injection paths fired
together at consumer runtime — Fabric's loader silently de-duped, but
NeoForge's classloader interpreted the duplicate injection as a
diamond-default-method conflict and crashed with
`IncompatibleClassChangeError: Conflicting default methods:
LayoutElement.setPosition` once classloading reached the loading screen.
The mixin was deleted (`AbstractWidgetMixin.java` plus its
`trove-gui.mixins.json` entry) — `@InjectedInterface` plus Allay's
sidecar emission is the sole injection mechanism now. The single
remaining mixin class is `GuiGraphicsExtractorAccessor` (pure accessor,
no interface-injection content).

### 5.5. `config-gui` (loader-neutral)

**Purpose:** Editor screens and widgets for displaying and mutating
`ModConfig` instances at runtime.

**Public API:**

- `client.gui.screen.ConfigScreen`, `ConfigOptionSubScreen`, `PositionEditScreen`.
- `client.gui.widget.config.*` — `Control` (interface), `ControlRegistry`,
  concrete controls (`IntTextControl`, `FloatTextControl`, `IntSliderControl`,
  `FloatSliderControl`, `ToggleControl`, `EnumCycleControl`, `SubScreenControl`,
  `TextControl`), and the list-widget host `ConfigListWidget`.

**Loader-side concerns:** none. `config-gui` is purely consumer-facing
widget code on top of `config` + `gui`'s primitives; no mixins, no
`@InjectedInterface` annotations, no loader manifest. After TR-017's
`gui` collapse, `config-gui` collapses with it — its only per-loader
edge was the transitive dep on `gui`. Publishes a single loader-neutral
JAR.

**Dependencies:** `common`, `config`, `gui`, `observables`.

### 5.6. `network` (loader-neutral)

**Purpose:** Networking helpers — packet codec utilities, request/response
tracking.

**Public API:**

- `network.TrovePacketCodecs` — codec utilities.
- `network.request.RequestTracker`, `network.request.ServerRequest` — request
  ID issuance and response correlation.

**Loader-side concerns:** none. The public API references only Mojang's
networking types (`net.minecraft.network.codec.PacketCodec`, etc.).
Loader-side registration of channel adapters happens at the consumer mod's
layer; Trove provides primitives, not wiring. Publishes a single
loader-neutral JAR (TR-003).

**Dependencies:** none.

---

## 6. Consumption Model

A downstream mod that wants to use Trove writes (in its per-loader
subproject — the Allay project's `loader` property pins this to one of
`fabric` / `neoforge` / `forge`):

```kotlin
// gradle.properties (consumer, root)
//   library_id=me.roundaround:trove

plugins {
  id("me.roundaround.allay") version "x.y.z"
}

// allay { … } block has no library-DSL knobs to set (the legacy DSL was retired and the
// `library { … }` block; `libBundle` is created eagerly by the plugin from
// the root `library_id` property).

dependencies {
  // BOM platform — pins versions for every me.roundaround:trove-* dep below.
  "libBundle"(platform("me.roundaround:trove-bom:1.0.0+26.1"))

  // Loader-neutral modules: spelled once, no loader axis (TR-003).
  "libBundle"("me.roundaround:trove-config")
  "libBundle"("me.roundaround:trove-network")

  // Per-loader modules: the loader segment matches THIS subproject's loader.
  // The fabric subproject spells trove-fabric-config-gui, the neoforge
  // subproject spells trove-neoforge-config-gui, the forge subproject
  // spells trove-forge-config-gui.
  "libBundle"("me.roundaround:trove-fabric-config-gui")

  // Transitive closure (e.g. config-gui → config, gui, observables, common;
  // gui → common; config → common, observables) flows from each module's
  // published POM. The consumer does not declare modules transitively.
}
```

…and Allay does the rest, per Allay SPEC §4.1, §5.4, and §5.9. The contract
Trove makes with Allay is summarized below.

### 6.1. Allay parameterization (shipped)

The library-identity parameterization that Trove's adoption originally
required has shipped in Allay (workspace `TASKS.md` Phase 0–20
feature-complete; verified end-to-end via `examplemod` M5 + P5.5). The
consumer surface is a single root `library_id` property + plain
Gradle-configuration deps on the eagerly-created `libBundle` configuration —
no `allay { library { … } }` DSL block. The `perLoader`
flag and the dependency-substitution rule that rewrote `trove-{module}` →
`trove-{loader}-{module}` are retired; consumers spell loader-suffixed coords
directly in each per-loader subproject's `build.gradle.kts`.

| Hardcoded in legacy Allay | Parameterized in current Allay |
|---|---|
| `me.roundaround:roundalib:{module}` artifact pattern | `{libGroup}:{libId}-{loader}-{module}` (per-loader modules) or `{libGroup}:{libId}-{module}` (loader-neutral modules) — both derived from the consumer's `library_id` root property |
| `me.roundaround.roundalib.*` relocation source | `{libGroup}.{libId}.*` — derived per resolved JAR's `(group, artifactId)` at Shadow time, so loader-neutral and per-loader artifacts both relocate to the same per-consumer namespace |
| `me.roundaround.roundalib.gen.BundleInfo` contract class | `{libGroup}.{libId}.gen.BundleInfo` |
| `roundalibBundle` configuration name | The literal `libBundle` , created eagerly at plugin-apply so the consumer's `dependencies { "libBundle"(...) }` block evaluates against an existing configuration |
| `assets/roundalib/` resource-path rewrite source | `assets/{libId}/` |
| `*.mixins.json` package field rewrite | unchanged (already content-aware) |
| Consumer-declared `modules.set(...)` + `moduleDependencies.set(...)` mirror of the library's internal graph | Removed. Module deps are declared as ordinary Maven coords on the `libBundle` configuration; transitive closure flows from the published POMs (§3.4); module versions are pinned by the BOM platform the consumer adds as a `platform(...)` dep. |

### 6.2. Module selection and transitive expansion

There is no `TroveModule` enum, no consumer-visible
"declare what to bundle" type, and no `LibModule.expandIds` machinery. The
consumer declares the module deps it wants directly on `libBundle`; Gradle
walks each module's POM and resolves the closure transitively. The graph
lives once, in the source of truth — the published POMs — and the rules in
§3.4 (`api(...)` for inter-module, `compileOnly(...)` for loader/game)
are what make that closure resolve correctly.

A consumer in its Fabric subproject that declares
`"libBundle"("me.roundaround:trove-fabric-config-gui")` gets
`trove-fabric-config-gui` (per-loader), `trove-fabric-gui` (per-loader),
`trove-config` (loader-neutral, TR-003), `trove-observables`
(loader-neutral, TR-003), and `trove-common` (loader-neutral, TR-003) on
the configuration without further declaration. `trove-fabric-core` is
pulled transitively via `trove-fabric-gui` → `trove-common` → no, wait —
`core`'s per-loader bootstrap is only pulled when something explicitly
depends on it. The dep graph in §3.4 shows everyone depends on `common`,
not `core`; `core` is pulled into the consumer's bundle only when a
loader subproject explicitly declares it (typically via `libBundle` so
the per-loader bootstrap runs in the consumer's runtime).

### 6.3. Loader-axis selection

The consumer's per-loader Gradle subproject knows its loader
(`fabric`, `neoforge`, `forge`) from `gradle.properties`
(`loader=fabric|neoforge|forge`). The consumer's `build.gradle.kts` spells
loader-suffixed Trove coords explicitly per-loader subproject — there is
no DSL flag or substitution rule that synthesizes the loader segment. The
fabric subproject's `dependencies { "libBundle"("me.roundaround:trove-fabric-config-gui") }`
becomes the neoforge subproject's
`"libBundle"("me.roundaround:trove-neoforge-config-gui")`, etc.

Loader-neutral modules (`common`, `observables`, `network`, `config`,
TR-003) are spelled once without a loader segment regardless of which
loader subproject is consuming them: every per-loader subproject's
`build.gradle.kts` references `me.roundaround:trove-config`, not
`trove-{loader}-config`.

Trove's responsibility is to publish the right coordinate shapes; the
consumer's responsibility is to spell them per loader subproject.

### 6.4. What Allay does at the consumer's build (recap)

Verbatim from Allay SPEC §5.4 and §5.9, applied to Trove:

1. Creates the `troveBundle` configuration eagerly at plugin-apply
   (`transitive = true`), adds `me.roundaround:trove-bom:{V}+{MC}` as a
   `platform(...)` dependency, and registers the per-loader dependency-
   substitution rule when `library.perLoader = true`. The consumer's
   `dependencies { troveBundle(...) }` declarations resolve against this
   configuration through whatever `repositories { … }` the build script
   declares (Maven Central, the Roundaround Maven, `mavenLocal()`, an
   internal mirror — Allay doesn't pin a repository for the library);
   transitive closure flows from each module's published POM per §3.4.
2. Generates `me.roundaround.trove.gen.BundleInfo` into the consumer's main
   source set, with `MOD_ID`, `GROUP_ID`, `VERSION`, `MINECRAFT_VERSION`,
   `FULL_VERSION` fields. Trove ships its own stub of this class so the modules
   are compilable standalone; Shadow excludes the stub from the bundled JAR.
3. Walks the bundled JARs with ASM during `processAnnotations`, picking up
   Trove's `@Mixin`, `@MixinEnv`, and `@InjectedInterface` declarations, and
   folding them into the consumer's manifest.
4. Reads each bundled JAR's `assets/trove/lang/*.json`, expands `${modId}`
   tokens against the consumer mod's ID, and merges them into the consumer's
   merged lang at `assets/{modId}/lang/*.json`.
5. Reads each bundled JAR's manifest (`fabric.mod.json`,
   `META-INF/neoforge.mods.toml`, or `META-INF/mods.toml` for Forge),
   extracts its `mixins` list, rewrites the package field to the relocated
   namespace, prefixes the file name with `{modId}.`, and emits the renamed
   file under the consumer's resources. Adds the renamed path to the
   consumer's manifest `mixins` array. The library's original manifest is
   excluded from Shadow output.
6. At Shadow time:
   - Relocates `me.roundaround.trove.*` → `{groupId}.{modId}.trove.*` in
     bytecode.
   - Rewrites `assets/trove/` → `assets/{modId}/`.
   - Excludes the library's lang files, mixin configs, manifest, and
     `BundleInfo` stub.
   - Rewrites text resources (mixin configs) so the relocated package is
     referenced consistently.

### 6.5. Consumer-visible end state

After the consumer's build:

- Consumer source code that wrote `import me.roundaround.trove.config.option.IntConfigOption;`
  compiles and runs against the relocated copy at
  `{groupId}.{modId}.trove.config.option.IntConfigOption`.
- The mod loader sees one mod (the consumer) with one manifest. Trove is
  invisible from the loader's perspective — it does not appear in the user's
  mod list and does not have its own lifecycle.
- Two consumer mods bundling Trove `1.0.0` and Trove `1.1.0` coexist in the
  same JVM without classpath collision.

These guarantees come from Allay; Trove's responsibility is to publish JARs
that satisfy Allay's bundling assumptions (clean public package, asset paths
under `assets/trove/`, mixin configs declared in the manifest, no stray
references to bundling-incompatible patterns).

---

## 7. Build & Publication

### 7.1. Build invocation

From the Trove repo root:

```sh
./gradlew :trove-fabric-core:build       # per-loader subproject
./gradlew :trove-neoforge-core:build     # per-loader subproject
./gradlew :trove-forge-core:build        # per-loader subproject
./gradlew :trove-common:build            # loader-neutral subproject (TR-003)
./gradlew :trove-observables:build       # loader-neutral subproject (TR-003)
./gradlew :trove-config:build            # loader-neutral subproject (TR-003)
./gradlew build                          # builds every subproject
```

Per-loader project paths are flat — `:trove-{loader}-{module}` — to avoid
Gradle's default-capability collision between sibling subprojects sharing a
leaf directory name. Loader-neutral project paths are also flat —
`:trove-{module}` — for symmetry. See `settings.gradle.kts`.

There is no `./gradlew publishMod` workflow at the Trove level — Trove is a
library, not a hosted mod, so Modrinth/CurseForge publishing (Allay SPEC
§5.14) is intentionally skipped (`modrinth.projectId` and
`curseforge.projectId` are not set in any subproject).

Maven publishing follows Allay SPEC §5.8 verbatim. When `selfHostedMavenUser`
and `selfHostedMavenPass` are set, every subproject's
`publishMavenPublicationToRoundaroundMavenRepository` task is configured. A
repo-level convenience task `publishAll` aggregates all **ten** publications
after TR-003 + TR-017: the **six loader-neutral JARs**
(`trove-common`, `trove-observables`, `trove-network`, `trove-config`,
`trove-gui`, `trove-config-gui`), the **three per-loader JARs**
(`trove-fabric-core`, `trove-neoforge-core`, `trove-forge-core`), plus
the `me.roundaround:trove-bom` POM-only artifact (§3.3) that pins every
module's version for consumer-side `libBundle` resolution. The BOM is
generated by a root-level Gradle task (no module subproject owns it — it
references all of them) and is published alongside the rest.

### 7.2. Variants

Trove does not declare variants. `allay { variants { ... } }` is unused; every
subproject ships a single base JAR.

### 7.3. Versioning

A single library version (e.g. `1.0.0`) covers all modules across all three
loaders in a release. Per-module independent versioning is out of scope. The
full artifact version is `{mod_version}+{minecraft_version}` per Allay's
composition rule.

### 7.4. Sources jars

Allay's `withSourcesJar()` (Allay SPEC §5.1) emits a sources JAR per
subproject. Trove publishes the sources JAR to Maven for IDE attach. Consumers
do **not** depend on the sources JAR — the binary JAR is the contract — but
their IDE may attach the sources for navigation, exactly as for any other
Maven dependency.

---

## 8. Removed / Replaced from RoundaLib

This section enumerates feature-level differences from the legacy RoundaLib
that any reader should understand before working in either tree.

| Legacy RoundaLib | Trove |
|---|---|
| Single Fabric-only build via `roundalib-gradle` plugin | Allay-driven, Fabric + NeoForge + Forge subprojects per module |
| `me.roundaround.roundalib.*` package | `me.roundaround.trove.*` package |
| `assets/roundalib/…` resources | `assets/trove/…` resources |
| `roundalib.mixins.json`, `roundalib-gui.mixins.json` | `trove-{loader}-{module}.mixins.json` per loader subproject |
| `RoundaLib implements ModInitializer` in `core` (public) | Loader-side bootstrap classes only; public API has no loader entrypoint type |
| `event.MinecraftClientEvents`, `event.ScreenInputEvent`, `event.ResourceManagerEvents` (Fabric API events) | `event.ClientLifecycle`, `event.ScreenInput` (loader-neutral), backed by per-loader adapters |
| `BuiltinResourcePack` (Fabric resource-pack API) | `me.roundaround.trove.resource.BuiltinResourcePack` — loader-neutral; per-loader `trove-{loader}-core` bridges wire into each loader's pack-discovery hook (`ResourceLoader.registerBuiltinPack` on Fabric, `AddPackFindersEvent` on NeoForge / Forge). Long-form `register(...)` takes `PackActivation` (NORMAL / DEFAULT_ENABLED / ALWAYS_ENABLED) instead of Fabric's `PackActivationType`. `shouldForceVersionCompat` consulted by the loader-neutral `ResourcePackProfileMixin` in `trove-common` |
| `roundalib-gui.classtweaker` (FabricLoom classtweaker format) | Equivalent accessor declared per-loader (Fabric: classtweaker or accessor mixin; NeoForge / Forge: their accessor formats) — or, when the bytecode is loader-neutral, a single accessor mixin in `common/` registered from each loader's mixin config |
| Maven id `me.roundaround:roundalib-{module}` | Maven id `me.roundaround:trove-{loader}-{module}` |
| `mod_id=roundalib`, `mod_id=roundalib-config-gui`, etc. | `mod_id=trove-{loader}-core`, `mod_id=trove-{loader}-config-gui`, etc. |
| Consumed by downstream mods via `implementation(project(":..."))` or as a Maven sources-shaded artifact | Consumed only via Allay's `library { … }` DSL, which resolves binary JARs from Maven |

The legacy `roundalib-gradle` Gradle plugin is retired entirely. Its
responsibilities are now split between Allay (build, publish, resource
population, annotation scanning, library bundling) and Trove's per-subproject
`build.gradle.kts` (source-merge, dependency declarations).

---

## 9. Open Questions / Out-of-Scope

These are explicitly *not* answered by this spec; they need decisions before
or during implementation.

1. **NeoForge / Forge mixin format.** NeoForge 26.1+'s and Forge 26.1+'s
   mixin/accessor declaration formats are whatever ships at the targeted
   versions. The `gui` module's accessor mixin works as a loader-neutral
   `common/` mixin registered from each loader's config (see the current
   `GuiGraphicsExtractorAccessor` implementation); a per-loader authoring
   path is the fallback only when the bytecode can't be shared.

2. **Cross-loader integration testing.** Whether Trove's CI runs an end-to-end
   "build a sample consumer mod for Fabric" + "for NeoForge" + "for Forge"
   smoke test is a CI choice, not a contract choice. The contract is
   per-subproject `./gradlew build` succeeding.

3. **Sample mod / documentation.** A top-level consumer-facing README has
   shipped (see [`README.md`](README.md)). An example consumer project
   exists at [`../examplemod/`](../examplemod/), exercising every Trove
   module on all three loaders. A RoundaLib → Trove migration guide has
   shipped at [`MIGRATION.md`](MIGRATION.md) (TR-008, 2026-05-17),
   covering the Gradle plugin swap, the `library_id` / `troveBundle`
   consumption shape, the package rename, and the few API contracts
   that genuinely changed (events, the removed
   `RoundaLib implements ModInitializer` entrypoint, the
   loader-neutralized `BuiltinResourcePack` helper, classtweaker →
   accessor mixin).

4. **API stability guarantees.** Trove's public API is loader-neutral by
   construction (§2.1), but whether the v1 release is itself ABI-stable across
   subsequent v1.x releases is a release-management choice, not a
   construction-time invariant.

---

## 10. Implementation Phasing (informational)

A reasonable order for the rewrite, end-to-end:

1. Land Allay's library-identity parameterization (§6.1). Without this Trove
   cannot bundle, even though it can publish.
2. Stand up the Trove repo skeleton: settings, root `gradle.properties`, the
   `modules/{module}/{common,fabric,neoforge,forge}/` layout, and one
   Allay-applied subproject (e.g. `modules/observables/fabric`) to validate
   the build.
3. Port `observables` (loader-trivial), then `core`, then `network` — the
   modules with the lightest loader-side glue. Start each module on the
   Fabric axis (the most-established loader-side glue patterns from
   RoundaLib), then bring up the NeoForge axis, then Forge.
4. Port `gui`, including the accessor mixin (loader-neutral in `common/`
   when bytecode permits, otherwise per-loader).
5. Port `config`, then `config-gui`.
6. Wire the per-module loader-side manifests, the inter-module dependency
   declarations, and the Maven publication aggregator.
7. Build a sample consumer mod against published Trove artifacts and verify
   Allay's bundling, relocation, lang merge, and mixin merge produce a
   working mod for Fabric, NeoForge, and Forge.

Each step is a discrete, committable unit. None of them is "rewrite all six
modules at once." All seven steps are complete in the v1.0.0-candidate
state: all six original modules ship on Fabric, NeoForge, and Forge, end-to-end
validated through [`../examplemod/`](../examplemod/). TR-003 + TR-017
together added a seventh subproject (the loader-neutral `common` module) and
collapsed five of the original six (`observables`, `network`, `config`,
`gui`, `config-gui`) to single loader-neutral artifacts. Only `core` retains
its per-loader axis. Final publication count: **9 JARs + BOM** down from
eighteen `(module, loader)` JARs + BOM pre-refactor (see §3.3 / §7.1).
Outstanding polish + carryover items live in the workspace
[`TASKS.md`](../claude-workdir/TASKS.md) under `TR-NNN`.
