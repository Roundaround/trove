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
  no upstream toolchain plugin of its own and no Fabric Loom dependency.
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
- **Module granularity.** Six modules — `core`, `observables`, `config`,
  `config-gui`, `gui`, `network` — published independently so a consumer mod
  pulls only the modules it actually uses.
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
- **Trove does not vendor Quilt or other loaders beyond Fabric, NeoForge, and
  Forge.** All three of those are first-class v1 targets; Quilt (and any
  hypothetical further loader) is on the roadmap but explicitly not in the v1
  contract.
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

Trove ships per `(module, loader)` JARs. The repository is a Gradle composite
build with three top-level loader axes — Fabric, NeoForge, and Forge — each
containing one Allay-applied subproject per module.

### 3.1. Repository layout

```
trove/
  settings.gradle.kts            # registers all subprojects
  build.gradle.kts               # root convention, no Allay applied here
  gradle.properties              # group_id, library version, MC version, loader versions
  modules/
    {module}/
      common/                    # loader-agnostic Java sources + resources
        src/main/java/…
        src/main/resources/…
      fabric/
        build.gradle.kts         # applies me.roundaround.allay, configureForLibrary()
        gradle.properties        # mod_id = trove-fabric-{module}, loader_version
        src/main/java/…          # Fabric-specific glue (entrypoints, mixin classes, FMJ)
        src/main/resources/…
      neoforge/
        build.gradle.kts         # applies me.roundaround.allay, configureForLibrary()
        gradle.properties        # mod_id = trove-neoforge-{module}, loader_version
        src/main/java/…          # NeoForge-specific glue
        src/main/resources/…
      forge/
        build.gradle.kts         # applies me.roundaround.allay, configureForLibrary()
        gradle.properties        # mod_id = trove-forge-{module}, loader_version
        src/main/java/…          # Forge-specific glue
        src/main/resources/…     # META-INF/mods.toml
```

Each `modules/{module}/{loader}/` is a standalone Allay project. Common Java
and resources live one level up under `modules/{module}/common/` and are wired
into the loader projects via Gradle's `sourceSets.main.java.srcDir(…)` /
`sourceSets.main.resources.srcDir(…)` against the `../common/src/main/...`
paths. The common directory is **not** itself a published Gradle project — it
holds raw source and resources only.

The six modules are: `core`, `observables`, `config`, `config-gui`, `gui`,
`network` (see §5).

### 3.2. Why source-merge instead of a published "common" artifact

A separately-published `trove-common-{module}` artifact would either:

- need a loader-agnostic runtime entrypoint (which doesn't exist; Fabric,
  NeoForge, and Forge all demand loader-side initialization), or
- need the consumer to depend on common + loader-specific simultaneously,
  pulling Trove's relocation surface to two artifacts and forcing Allay's
  bundler to handle a multi-artifact graph.

Source-merge keeps the published surface to one JAR per `(module, loader)`,
makes Allay's bundler logic identical across loaders, and removes the
classpath-ordering question entirely. A consumer mod sees a single Trove
artifact per module and never needs to reason about a "common base".

### 3.3. Loader-axis publication coordinates

Each `(module, loader)` publishes as:

```
me.roundaround:trove-{loader}-{module}:{mod_version}+{minecraft_version}
```

For example:

- `me.roundaround:trove-fabric-core:5.0.0+26.1`
- `me.roundaround:trove-neoforge-config-gui:5.0.0+26.1`
- `me.roundaround:trove-forge-config-gui:5.0.0+26.1`

The `mod_version` and `minecraft_version` segments come from
`gradle.properties` per Allay's full-version composition rule (Allay SPEC §5.1).

In addition to the eighteen `(module, loader)` JARs (6 modules × 3 loaders),
each release publishes a **Bill of Materials** artifact:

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

The dependency graph (carried over from RoundaLib):

```
observables  → (no Trove deps)
core         → (no Trove deps)
network      → (no Trove deps)
gui          → (no Trove deps; depends on Mojang client only)
config       → core, observables
config-gui   → config, gui, observables
```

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
2. **Loader / game / shared-mixin deps via `compileOnly(...)`.** Trove modules
   compile against the active loader (Fabric Loader, NeoForge, Forge), the
   Mojang game JARs, Sponge-mixin, ASM, and the rest of Allay's compile-classpath
   ammunition. None of those belong in Trove's published POMs — the consumer
   mod brings its own copy of each via Allay's standard configurators
   (CompilationConfigurator). Declaring them as `compileOnly` keeps them off
   the POM and out of the consumer's `troveBundle` resolution closure. With
   `java-library` / `maven-publish` defaults, `compileOnly` is the right
   scope for "compile against this but don't ship a transitive dep on it";
   Trove SHOULD NOT use `implementation` for these, since Gradle's default
   `runtime`-scope mapping would still leak them into the POM.

If either rule is violated, the consumer's `troveBundle` resolution either
under-resolves (missing inter-module deps if `implementation` is used in
place of `api`) or over-resolves (loader / game JARs flowing onto `troveBundle`
if `implementation`/`api` is used in place of `compileOnly`). Both are
architecturally observable in the published POMs and the SPEC §10 contract
includes a check that reads the POMs back out and validates the scope split.

Single-loader artifact selection is automated in Allay: a consumer in a
fabric-loader Gradle build writes `troveBundle("me.roundaround:trove-config-gui")`
without thinking about the loader axis, and Allay's `library.perLoader = true`
flag turns on the dependency-substitution rule (Allay SPEC §4.1) that
rewrites the resolution to `trove-fabric-config-gui` at the consumer's build
time.

### 3.5. Single-loader-per-build invariant

A consumer mod targets exactly one loader per Gradle build. Allay's
one-project-one-loader rule (Allay SPEC §1.2, "multi-loader cross-compilation
is not in scope") propagates: the consumer's Allay configuration declares its
loader, and Allay resolves Trove's matching loader-axis artifacts. Mixing
`trove-fabric-*`, `trove-neoforge-*`, and `trove-forge-*` in the same build is
unsupported and should fail loudly.

---

## 4. Build with Allay

Each loader-axis subproject is a vanilla Allay consumer running in
`configureForLibrary()` mode (Allay SPEC §4.5). The library-mode flag has the
following consequences for Trove subprojects, taken straight from Allay:

- `populateModResources` is disabled. Trove modules author their `fabric.mod.json`
  / `neoforge.mods.toml` and their mixin config files by hand, in
  `src/main/resources/`. The published JAR carries the manifest exactly as
  authored — there is no auto-generation step at the library's own build time.
- `Constants` generation is disabled. Trove modules don't bake their identity
  into a generated class; they reference `me.roundaround.trove.gen.BundleInfo`
  at runtime, which the *consumer's* Allay build generates against the consumer
  mod's identity (Allay SPEC §5.4 step 2).
- The relocating shadow JAR is disabled. Trove publishes a normal JAR; consumers
  do the relocation in their own builds.

Annotation processing (`processAnnotations`, Allay SPEC §5.6) is the one
feature Trove modules retain from Allay's normal flow: Trove's own loader-axis
sources use `@MixinEnv`, `@InjectedInterface`, and the loader's `@Mixin`
annotation, and Allay scans them at the consumer's build to merge them into
the consumer's manifest. This is fundamental to the binary-JAR consumption
model — the bundled Trove JAR contributes its mixin set to the consumer mod's
loader without needing to be a separately-loaded mod.

### 4.1. Per-subproject `build.gradle.kts`

Every `modules/{module}/{loader}/build.gradle.kts` looks roughly like:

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

There is **no** Loom plugin, no Architectury plugin, no fabric-loom, no
ForgeGradle/NeoGradle. Allay alone provides the toolchain.

### 4.2. Properties

Each subproject's `gradle.properties` carries:

| Property | Value |
|---|---|
| `group_id` | `me.roundaround` |
| `mod_id` | `trove-{loader}-{module}` |
| `mod_version` | the Trove version (shared across modules and loaders) |
| `minecraft_version` | `26.1` (or higher) |
| `loader_version` | per-loader |

The root `gradle.properties` carries the shared `group_id`, `mod_version`, and
`minecraft_version`; each subproject inherits these and overrides `mod_id` and
`loader_version` locally.

### 4.3. Annotations directory

Trove uses Allay's published API jar (Allay SPEC §7) for its own annotations.
The `me.roundaround.trove.*` namespace introduces no new annotations of its
own; mixin-environment overrides use Allay's `@MixinEnv`, interface injection
uses Allay's `@InjectedInterface`, and entrypoint discovery uses Allay's
`@Entrypoint`. This keeps the consumer's mental model uniform — one annotation
set across the consumer's own mod code and across Trove's bundled bytecode.

### 4.4. Loader manifests authored in-tree

Because library mode disables `populateModResources`:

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

All three manifests reference Trove's mod ID (`trove-{loader}-{module}`) — but
in the *consumer's* bundled output, the manifest is excluded entirely (Allay
SPEC §5.4 step 5 / §5.9: library FMJs are not folded into the consumer FMJ;
the library is not a separately-loaded mod). The hand-authored manifest exists
only so Trove's modules can be loaded standalone for development and integration
testing.

---

## 5. Modules

Each module section below lists: the module's purpose, its public API surface
(as it must appear at `me.roundaround.trove.*`), the loader-side concerns each
loader subproject must implement to honor that surface, and any inter-module
dependencies. Implementation details inside the package — concrete classes,
helpers — are not enumerated here unless they form part of the public API.

### 5.1. `core`

**Purpose:** Cross-cutting utilities and adapters used by every other module.

**Public API (`me.roundaround.trove.*`):**

- `Trove` — module-level entry holding the shared `Logger` and version
  constants. No `implements ModInitializer` — that lives in the loader subprojects.
- `util.PathAccessor` — abstraction over the runtime's game-dir / config-dir
  resolution. Public methods take a string path and return a `Path` resolved
  against the runtime root. The implementation is provided per loader and
  registered at loader bootstrap time via a `PathAccessor.bootstrap(impl)`
  call from the loader subproject; consumer mods never call `bootstrap`
  directly.
- `util.LoggerOutputStream` — `OutputStream` adapter that forwards lines to a
  given `Logger` at a given level. Loader-neutral.
- `event.ClientLifecycle` — coarse client-lifecycle event surface (`onStart`,
  `onTick`, `onResourceReload`). Loader subprojects bind these to the loader's
  native event mechanism (Fabric's `ClientLifecycleEvents`/`ClientTickEvents`/
  `ResourceManagerHelper`; NeoForge's `IEventBus` lifecycle events). Consumer
  mods interact only with `ClientLifecycle.subscribe(…)`.
- `event.ScreenInput` — keyboard/mouse hooks at the `Screen` layer. Backed by
  loader-side code that, on Fabric, uses a mixin into `Screen` and on NeoForge,
  uses NeoForge's `ScreenEvent` hooks. Consumer mods see only the loader-neutral
  callback registration.
- `env.Env` — enum `{ CLIENT, SERVER }` with a single accessor
  `Env.current()`. Loader-side glue populates the value at bootstrap. Replaces
  every `EnvType`/`Dist` reference in legacy RoundaLib.

**Loader-side concerns:**

- **Fabric:** a `ModInitializer` that calls `PathAccessor.bootstrap(...)`,
  `Env.bootstrap(EnvType.SERVER → Env.SERVER, …)`, and registers the
  `ClientLifecycle`/`ScreenInput` adapters. Mixins as needed for `Screen` input
  hooks. `fabric.mod.json` declares its entrypoint.
- **NeoForge:** equivalent `@Mod`-annotated entry doing the same registration,
  using NeoForge's event bus. Mixins as needed for screen hooks (only if
  NeoForge doesn't expose the equivalent hook natively).
- **Forge:** equivalent `@Mod`-annotated entry under
  `net.minecraftforge.fml.common.Mod`, with Forge's `IEventBus`/`ModContainer`
  constructor shape; structurally near-identical to the NeoForge glue. Mixins
  as needed for screen hooks. `META-INF/mods.toml` declares the mod ID.

**Dependencies:** none on other Trove modules.

### 5.2. `observables`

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
loader references; the `:fabric:`, `:neoforge:`, and `:forge:` subprojects
all compile the same common sources with no loader-specific glue, no mixins,
and no event-bus adapters. The three loader artifacts exist solely to satisfy
the single-loader-per-consumer rule (§3.5) — a consumer pulling
`trove-fabric-observables` gets bytecode-identical content to what a NeoForge
or Forge consumer pulls, repackaged under the matching axis coordinates.

**Dependencies:** none.

### 5.3. `config`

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

**Loader-side concerns:**

- **Fabric:** hooks into Fabric's server-lifecycle and connected-world events
  to drive `ConnectedWorldContext` and `WorldScopedFileStore`. No public API
  consequence.
- **NeoForge:** equivalent NeoForge event subscriptions.
- **Forge:** equivalent Forge event subscriptions (Forge 26.1+'s event bus
  carries the same lifecycle hooks NeoForge does).

All three loaders use `me.roundaround.trove.PathAccessor` (from `core`) to
resolve the config-dir; the `core` module's loader subproject is responsible
for bootstrapping that.

**Dependencies:** `core`, `observables`.

### 5.4. `gui`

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
- `client.gui.screen.*` — `BaseScreen`, `ScreenParent`.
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

**Dependencies:** none on other Trove modules. (The legacy `gui` module has no
dependencies on `core`/`observables`; this stays.)

### 5.5. `config-gui`

**Purpose:** Editor screens and widgets for displaying and mutating
`ModConfig` instances at runtime.

**Public API:**

- `client.gui.screen.ConfigScreen`, `ConfigOptionSubScreen`, `PositionEditScreen`.
- `client.gui.widget.config.*` — `Control` (interface), `ControlRegistry`,
  concrete controls (`IntTextControl`, `FloatTextControl`, `IntSliderControl`,
  `FloatSliderControl`, `ToggleControl`, `EnumCycleControl`, `SubScreenControl`,
  `TextControl`), and the list-widget host `ConfigListWidget`.

**Loader-side concerns:** none beyond what `core` and `gui` provide. Both
loader subprojects compile the same common sources with no additional glue.

**Dependencies:** `config`, `gui`, `observables`.

### 5.6. `network`

**Purpose:** Networking helpers — packet codec utilities, request/response
tracking.

**Public API:**

- `network.TrovePacketCodecs` — codec utilities.
- `network.request.RequestTracker`, `network.request.ServerRequest` — request
  ID issuance and response correlation.

**Loader-side concerns:** the public API references only Mojang's networking
types (`net.minecraft.network.codec.PacketCodec`, etc.). Loader-side
registration of channel adapters happens at the consumer mod's layer; Trove
provides primitives, not wiring. (If 26.1+ Mojang networking is uniform enough
across loaders that no adapter is needed, the loader subprojects compile
identical bytecode and exist only for axis-coordinate purposes per §3.5.)

**Dependencies:** none.

---

## 6. Consumption Model

A downstream mod that wants to use Trove writes:

```kotlin
// gradle.properties (consumer)
//   library_id=me.roundaround:trove

plugins {
  id("me.roundaround.allay") version "x.y.z"
}

allay {
  library {
    version.set("5.0.0")    // pins me.roundaround:trove-bom:5.0.0+26.1 as a
                            //   platform on troveBundle, so the deps below are
                            //   version-less
    perLoader.set(true)     // dep-substitution rewrites trove-{module} →
                            //   trove-{loader}-{module} at resolution time
  }
}

dependencies {
  troveBundle("me.roundaround:trove-config-gui")
  troveBundle("me.roundaround:trove-network")
  // Transitive closure (config, gui, observables, core) flows from each
  // module's published POM. Allay does not introspect a hand-written module
  // list — the graph lives in §3.4 and is realized in Trove's POMs.
}
```

…and Allay does the rest, per Allay SPEC §4.1, §5.4, and §5.9. The contract
Trove makes with Allay is summarized below.

### 6.1. Allay parameterization (shipped)

The library-identity parameterization that Trove's adoption originally
required has shipped in Allay (workspace `TASKS.md` Phase 0–20
feature-complete; verified end-to-end via `examplemod` M5 + P5.5). For
historical context, the parameterization replaced hard-coded RoundaLib
identity in Allay with `library_id`-driven derivations and shifted the
consumer surface from a DSL-declared module list to a Gradle-configuration
flow:

| Hardcoded in legacy Allay | Parameterized in current Allay |
|---|---|
| `me.roundaround:roundalib:{module}` artifact pattern | `{libGroup}:{libId}-{loader}-{module}` derived from `library_id` (§3.2 of Allay SPEC) |
| `me.roundaround.roundalib.*` relocation source | `{libGroup}.{libId}.*` derived from `library_id` |
| `me.roundaround.roundalib.gen.BundleInfo` contract class | `{libGroup}.{libId}.gen.BundleInfo` |
| `roundalibBundle` configuration name | `{libId}Bundle`; created **eagerly at plugin-apply** so the consumer's `dependencies { troveBundle(...) }` block evaluates against an existing configuration |
| `assets/roundalib/` resource-path rewrite source | `assets/{libId}/` |
| `*.mixins.json` package field rewrite | unchanged (already content-aware) |
| Consumer-declared `modules.set(...)` + `moduleDependencies.set(...)` mirror of the library's internal graph | Removed. Module deps are declared as ordinary Maven coords on the `{libId}Bundle` configuration; transitive closure flows from the published POMs (§3.4); module versions are pinned by the BOM platform Allay adds from `library.version` (§3.3). |

Trove consumers opt in via the `library_id` property in `gradle.properties`;
the historical `me.roundaround:roundalib` consumer path is unchanged because
RoundaLib still publishes that artifact-id pattern. A future generic rename
of `troveBundle` to `libBundle` is tracked separately in the workspace
TASKS.md under AL-002.

### 6.2. Module selection and transitive expansion

There is no `TroveModule` enum, no consumer-visible
"declare what to bundle" type, and no `LibModule.expandIds` machinery. The
consumer declares the module deps it wants directly on `troveBundle`; Gradle
walks each module's POM and resolves the closure transitively. The graph
lives once, in the source of truth — the published POMs — and the rules in
§3.4 (`api(...)` for inter-module, `compileOnly(...)` for loader/game)
are what make that closure resolve correctly.

A consumer that declares `troveBundle("me.roundaround:trove-config-gui")`
gets `trove-config`, `trove-gui`, `trove-observables` (and via `trove-config`,
`trove-core`) on the configuration without further declaration. With
`library.perLoader = true`, all of those resolve through the
loader-axis-rewrite to their `trove-{loader}-{module}` variants.

### 6.3. Loader-axis selection

The consumer's Allay project knows its loader (`fabric`, `neoforge`, or
`forge`) from `gradle.properties` (`loader=fabric|neoforge|forge`). Setting
`library.perLoader = true` in the `allay { library { … } }` DSL turns on
Allay's *dependency-substitution* rule (Allay SPEC §4.1) that rewrites
`{libGroup}:{libId}-{module}` → `{libGroup}:{libId}-{loader}-{module}` at
`troveBundle` resolution time. The consumer's `dependencies { … }` block
therefore stays loader-portable across multi-loader builds:
`troveBundle("me.roundaround:trove-config-gui")` resolves to
`me.roundaround:trove-fabric-config-gui:V+MC` in a Fabric build,
`me.roundaround:trove-neoforge-config-gui:V+MC` in a NeoForge build, and
`me.roundaround:trove-forge-config-gui:V+MC` in a Forge build, with no
consumer-side conditionals.

Trove's responsibility is to publish the loader-axis coordinates; Allay's
responsibility is to compose / rewrite them.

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
- Two consumer mods bundling Trove `5.0.0` and Trove `5.1.0` coexist in the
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
./gradlew :trove-fabric-core:build
./gradlew :trove-neoforge-core:build
./gradlew :trove-forge-core:build
./gradlew build                  # builds all (module, loader) pairs
```

(Project paths are flat — `:trove-{loader}-{module}` — to avoid Gradle's
default-capability collision between sibling subprojects sharing a leaf
directory name. See `settings.gradle.kts`.)

There is no `./gradlew publishMod` workflow at the Trove level — Trove is a
library, not a hosted mod, so Modrinth/CurseForge publishing (Allay SPEC
§5.14) is intentionally skipped (`modrinth.projectId` and
`curseforge.projectId` are not set in any subproject).

Maven publishing follows Allay SPEC §5.8 verbatim. When `selfHostedMavenUser`
and `selfHostedMavenPass` are set, every subproject's
`publishMavenPublicationToRoundaroundMavenRepository` task is configured. A
repo-level convenience task `publishAll` aggregates all **nineteen**
publications: the eighteen `(module, loader)` JARs (6 modules × 3 loaders)
plus the `me.roundaround:trove-bom` POM-only artifact (§3.3) that pins every
module's version for consumer-side `troveBundle` resolution. The BOM is
generated by a root-level Gradle task (no module subproject owns it — it
references all of them) and is published alongside the rest.

### 7.2. Variants

Trove does not declare variants. `allay { variants { ... } }` is unused; every
subproject ships a single base JAR.

### 7.3. Versioning

A single library version (e.g. `5.0.0`) covers all modules across all three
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
| `BuiltinResourcePack` (Fabric resource-pack API) | Removed; consumer mods register their own resource packs through their loader |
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

2. **Quilt addition.** Adding a fourth loader follows the pattern in §3 —
   a new `quilt/` subproject per module, identical common-source merge —
   but is not part of the v1 release. (Forge IS in v1; only loaders beyond
   the v1 set of `fabric` / `neoforge` / `forge` are deferred.)

3. **Cross-loader integration testing.** Whether Trove's CI runs an end-to-end
   "build a sample consumer mod for Fabric" + "for NeoForge" + "for Forge"
   smoke test is a CI choice, not a contract choice. The contract is
   per-subproject `./gradlew build` succeeding.

4. **Sample mod / documentation.** A top-level consumer-facing README has
   shipped (see [`README.md`](README.md)). An example consumer project
   exists at [`../examplemod/`](../examplemod/), exercising every Trove
   module on all three loaders. A RoundaLib → Trove migration guide has
   shipped at [`MIGRATION.md`](MIGRATION.md) (TR-008, 2026-05-17),
   covering the Gradle plugin swap, the `library_id` / `troveBundle`
   consumption shape, the package rename, and the few API contracts
   that genuinely changed (events, the removed
   `RoundaLib implements ModInitializer` entrypoint, the retired
   `BuiltinResourcePack` helper, classtweaker → accessor mixin).

5. **API stability guarantees.** Trove's public API is loader-neutral by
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
modules at once." All seven steps are complete in the v5.0.0-candidate
state: all six modules ship on Fabric, NeoForge, and Forge (eighteen
`(module, loader)` artifacts plus the `trove-bom`), end-to-end validated
through [`../examplemod/`](../examplemod/). Outstanding polish + carryover
items live in the workspace [`TASKS.md`](../claude-workdir/TASKS.md) under
`TR-NNN`.
