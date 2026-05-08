# Trove — Implementation Tasks

This is the work plan for taking Trove from its current `gradle init` skeleton
to a publishable v5.0.0. It is organized by phase per `SPEC.md` §10, but
broken into smaller checkable items with a portability assessment for each
RoundaLib module.

**Conventions used here:**

- Each task is one committable unit. Don't batch unrelated tasks into one PR.
- "Port from RoundaLib" means: copy source from `../roundalib/modules/{module}/src/`,
  rename package `me.roundaround.roundalib` → `me.roundaround.trove`, then apply
  the **Required edits** listed below for that module. Do not blind-port —
  loader-coupled code from RoundaLib will violate SPEC §2.1.
- The two architectural invariants (SPEC §2) are non-negotiable. If a port
  introduces a `net.fabricmc.*` or `net.neoforged.*` import in
  `me.roundaround.trove.*` (loader-neutral package), it's wrong, even if it
  compiles.

---

## Phase 0 — Preconditions (blocking)

These are not Trove tasks per se — they unblock Trove. Without them, even a
perfectly-implemented Trove cannot be bundled by a consumer.

- [x] **Land Allay's library-identity parameterization.** Landed in Allay
  SPEC §4.1: `library.coordinates` DSL field with derivation table
  (`libGroup`, `libId`, `libPackagePrefix`, `bundleConfigurationName`,
  `bundleInfoClass`, `assetNamespace`, `moduleArtifactId`). Default still
  `me.roundaround:roundalib`, so existing consumers keep working.
- [x] **Land Allay's `library.perLoader` flag.** Landed in Allay SPEC §4.1:
  when `true`, the resolved per-module artifact ID is
  `{libId}-{loader}-{moduleId}` (e.g. `trove-fabric-core`). Default `false`.
- [x] **Replace Allay's hardcoded `LibModule` enum** with a declarative graph.
  Landed in Allay SPEC §4.1: `library.modules` is `Set<String>` and
  `library.moduleDependencies` is `Map<String, Set<String>>`. Trove supplies
  its dependency graph as data, not as code in Allay.
- [x] **Land Allay's first-class NeoForge support.** Landed in Allay README
  "Per-loader notes": `loader=neoforge` selects NeoForge's manifest format
  (`META-INF/neoforge.mods.toml`), Maven repo, main-class catalog, and
  mixin-config discovery. NeoForge is a peer of Fabric, not a stretch goal.
- [x] **Allay reads required properties from subproject `gradle.properties`.**
  Discovered 2026-05-04 during Trove Phase 1 validation; landed the same day.
  `AllayProperties` now resolves each property via
  `SubprojectPropertyValueSource.orElse(providers.gradleProperty(...))`,
  registering `${project.projectDir}/gradle.properties` as a CC build input.
  Subproject overrides win over root, mirroring `findProperty()` semantics.
  See `../allay/SUBPROJECT_PROPERTIES_FIX.md` for the proposal that drove
  this change.

The Fabric axis can be released ahead of NeoForge support. Phase 0 is
unblocked end-to-end; Trove Phase 1 (`./gradlew projects`) configures cleanly.

---

## Phase 1 — Repo skeleton

Goal: `./gradlew projects` lists the twelve `(module, loader)` subprojects
and `./gradlew help` works at every subproject. No Java compiled yet.

- [x] **Root `gradle.properties`** carries the shared identity per SPEC §4.2.
- [x] **`settings.gradle.kts`** registers all twelve subprojects under
  `:modules:{module}:{loader}` with `pluginManagement` pointing at
  mavenLocal + Roundaround Maven + Gradle Plugin Portal.
- [x] **Root `build.gradle.kts`** carries no Allay convention; defines the
  `publishAll` aggregator task per SPEC §7.1.
- [x] **`gradle/libs.versions.toml`** declares the Allay plugin version
  (`0.1.0-SNAPSHOT`). No fabric-loom or NeoGradle entries.
- [x] **Per-subproject scaffolding** for all twelve `(module, loader)` pairs:
  Allay-applied `build.gradle.kts` with `configureForLibrary()` and
  `../common/src/main/{java,resources}/` source-merge; per-subproject
  `gradle.properties` with `mod_id` / `loader` / `loader_version`. Empty
  `common/src/main/{java,resources}/` directories per module.
- [x] **Hand-authored loader manifests** authored as Phase 1 stubs (no
  entrypoints/mixins yet — those land per-module in Phase 2):
  six `fabric.mod.json` and six `META-INF/neoforge.mods.toml`.
- [x] **`me.roundaround.trove.gen.BundleInfo` stub** at
  `modules/core/common/src/main/java/me/roundaround/trove/gen/BundleInfo.java`.

**Validation:** `./gradlew projects` lists all twelve;
`./gradlew :modules:observables:fabric:help` and
`./gradlew :modules:config-gui:neoforge:help` configure cleanly with Allay
applied (verified 2026-05-04).

---

## Phase 2 — Module ports

Recommended order (SPEC §10): `observables` → `core` → `network` → `gui` →
`config` → `config-gui`. Easiest first so the loader-side bootstrap conventions
solidify before they're heavily depended on.

For every module, the structure of the port task is:

1. Move common Java to `modules/{module}/common/src/main/java/`.
2. Apply the **Required edits** below (the Fabric-coupling fixes).
3. Author per-loader bootstrap glue under `modules/{module}/{loader}/src/main/java/me/roundaround/trove/{loader}/`.
4. Author the loader manifests + mixin configs under `…/src/main/resources/`.
5. Wire inter-module deps in `build.gradle.kts` per SPEC §3.4.
6. `./gradlew :modules:{module}:{loader}:build` succeeds standalone for both
   loaders.

### 2.1 `observables` (port effort: trivial) — COMPLETE

RoundaLib source: `../roundalib/modules/observables/src/main/java/me/roundaround/roundalib/observable/`
(11 files: `Observable`, `Subject`, `Computed`, `Subscription`, `Mapper`,
`Tuple`, `Observer`, plus `*Impl` siblings.)

- [x] Port all 11 files with package rename. Verified clean: zero
  `fabricmc` / `mojang` / `net.minecraft` / `neoforged` imports.
- [x] Fabric subproject is a pass-through; bytecode-identical to what
  NeoForge will compile when re-enabled.
- [x] NeoForge subproject muted via `allay_disabled=true` (NeoForge 26.x
  not yet on Maven). Source-merge is wired; the
  `allay { configureForLibrary() }` block is omitted while disabled and
  must be restored when the property is removed.
- [x] No inter-module deps.

**Validation (2026-05-04):**
- `./gradlew :modules:observables:fabric:build` → BUILD SUCCESSFUL with
  configuration-cache enabled and Allay's default `java_version=25`.
  ProcessAnnotations reports `0 entrypoints, 0 mixins, 0 injected
  interfaces`, populateModResources is SKIPPED (library mode), and the
  jar/variantJars chain completes cleanly.

### 2.2 `core` (port effort: largest rewrite) — COMPLETE

RoundaLib source: `../roundalib/modules/core/src/main/java/me/roundaround/roundalib/`
(11 files across `event/`, `mixin/`, `util/`, plus `RoundaLib.java`.)

The legacy `core` is fully entangled with Fabric — `ModInitializer`,
`FabricLoader`, Fabric `Event<T>`, `EnvType`. The **public** Trove `core`
must expose only the loader-neutral surface from SPEC §5.1; everything
loader-specific gets pushed down into the per-loader subproject.

**Validation (re-run 2026-05-07):** both
`./gradlew :modules:core:fabric:build` and
`:modules:core:neoforge:build` are GREEN end-to-end. The earlier
2026-05-04 blocker turned out to be already-fixed in Allay's
`CompilationConfigurator`: `addFabricInstallerLibraries` reads
`fabric-installer.json` from the loader JAR and declares each
library (sponge-mixin, ASM, mixinextras, …) as `implementation`,
and `addNeoForgeForgeUserdevLibraries` reads `config.json` from
`-userdev.jar` and declares NeoForge/Forge's library list. The
remaining NeoForge compile error (`FMLEnvironment.dist` missing) was
local: NeoForge 26.1+ replaced the static field with a static
method `getDist()`. Fixed in `TroveNeoForgeMod`.

ProcessAnnotations on `:modules:core:fabric:build` reports
`1 entrypoints, 3 mixins, 0 injected interfaces` (the entrypoint is
`TroveFabricEntrypoint`; the three mixins are
`MinecraftMixin`/`ScreenMixin`/`ServerPacksSourceMixin`).
ProcessAnnotations on `:modules:core:neoforge:build` reports
`0 entrypoints, 0 mixins, 0 injected interfaces` — correct, because
NeoForge mod discovery is `@Mod`-driven and Trove ships no
NeoForge-side mixins on `core`.

**Common (loader-neutral) surface authored (SPEC §5.1):**

- [x] `me.roundaround.trove.Trove` — `LOGGER` + version constants pulled
  from `BundleInfo`. No `implements ModInitializer`.
- [x] `me.roundaround.trove.util.PathAccessor` — interface with
  game/config/world dir resolution + `bootstrap(impl)` via a private
  `Holder` static (interfaces can't carry mutable static state directly).
  `ConfigFormat` enum nested.
- [x] `me.roundaround.trove.env.Env` — `enum { CLIENT, SERVER }` with
  volatile `current` + `bootstrap(...)`.
- [x] `me.roundaround.trove.event.ClientLifecycle` — `onStart` / `onTick` /
  `onResourceReload(Phase)` static API; `dispatchStart` / `dispatchTick`
  / `dispatchResourceReload` package-public (loader-internal).
- [x] `me.roundaround.trove.event.ScreenInput` — `subscribe(Handler)` +
  `dispatch(Screen, KeyEvent)` (loader-internal).
- [x] `me.roundaround.trove.event.Subscription` — duplicate of the
  observables type per §3.4 dep-graph constraint (core has no Trove deps).
- [x] `me.roundaround.trove.util.LoggerOutputStream` — verbatim port.

**Fabric-side glue (`modules/core/fabric/src/main/java/me/roundaround/trove/fabric/`):**

- [x] `TroveFabricEntrypoint` annotated `@Entrypoint(MAIN)` — bootstraps
  `Env` from `FabricLoader.getInstance().getEnvironmentType()` and
  `PathAccessor` from a new `FabricPathAccessor`.
- [x] `FabricPathAccessor` — wires `ServerLifecycleEvents.SERVER_STOPPED`
  to clear worldDir; `onWorldSessionCreating(...)` is invoked by
  `ServerPacksSourceMixin`.
- [x] Three mixins ported: `MinecraftMixin` (init → dispatchStart;
  handleKeybinds → dispatchTick), `ScreenMixin` (keyPressed →
  ScreenInput.dispatch), `ServerPacksSourceMixin` (createPackRepository
  HEAD/RETURN → dispatchResourceReload + worldDir capture).
- [x] `trove-fabric-core.mixins.json` authored under `src/main/resources/`
  with package `me.roundaround.trove.fabric.mixin`.
- [x] `fabric.mod.json` declares the `main` entrypoint and the mixin config.

**NeoForge-side glue (`modules/core/neoforge/src/main/java/me/roundaround/trove/neoforge/`):**

- [x] `TroveNeoForgeMod` annotated `@Mod("trove-neoforge-core")` —
  bootstraps `Env` from `FMLEnvironment.getDist()`, `PathAccessor` from a new
  `NeoForgePathAccessor`. Wires `FMLClientSetupEvent` →
  `ClientLifecycle.dispatchStart()` on the mod bus.
- [x] `NeoForgePathAccessor` — game/config dirs via `FMLPaths`; worldDir
  populated from `ServerAboutToStartEvent` and cleared by
  `ServerStoppedEvent` (subscribed via the event bridge).
- [x] `NeoForgeEventBridge` subscribes on `NeoForge.EVENT_BUS`:
  `ClientTickEvent.Post → dispatchTick`; `ScreenEvent.KeyPressed.Pre →
  ScreenInput.dispatch` (cancels event when handler returns true);
  `ServerAboutToStartEvent` / `ServerStoppedEvent` → world-dir tracking.
- [x] `loader_version` updated to `26.1.2.41-beta` (NeoForge's MC 26.1
  beta on `https://maven.neoforged.net/releases/`); `allay_disabled=true`
  removed and the `allay { configureForLibrary() }` block restored.

**Removed (per SPEC §8):**

- [x] `BuiltinResourcePack` and its companion `PackMixin` — both depended
  on Fabric's resource-pack API; consumer mods now own their own
  resource-pack registration.
- [x] Public-API `net.fabricmc.api.ModInitializer` reference. The legacy
  `RoundaLib implements ModInitializer` becomes a Fabric-side-only
  `TroveFabricEntrypoint`.

**Dependencies:** none on other Trove modules.

### 2.3 `network` (port effort: trivial) — COMPLETE

RoundaLib source: `../roundalib/modules/network/src/main/java/me/roundaround/roundalib/network/`
(3 files: `RoundaLibPacketCodecs`, `request/RequestTracker`, `request/ServerRequest`.)

- [x] Ported all 3 with package rename. `RoundaLibPacketCodecs` →
  `TrovePacketCodecs`. Verified clean: no `fabricmc` / `neoforged` imports.
  Only `net.minecraft.*`, `io.netty.*`, `java.*`, `org.jetbrains.annotations.*`.
- [x] Both loader subprojects are bytecode-identical pass-throughs (same as
  `observables`). No mixins, no glue.
- [x] No inter-module deps.

**Validation (2026-05-07):** `./gradlew :modules:network:fabric:build` and
`:modules:network:neoforge:build` both BUILD SUCCESSFUL.
ProcessAnnotations reports `0/0/0` for both loaders (no entrypoints,
no mixins, no injected interfaces — as expected for a pure-Java
pass-through module).

### 2.4 `gui` (port effort: medium — Mojang-heavy, light Fabric-coupling) — COMPLETE

RoundaLib source: `../roundalib/modules/gui/src/main/java/me/roundaround/roundalib/client/gui/`
(38 .java files across `layout/`, `widget/`, `screen/`, `icon/`, `util/`,
`render/state/`, plus the `mixin/GuiGraphicsExtractorAccessor` sibling under
`me.roundaround.roundalib.mixin.*` and the `roundalib-gui.classtweaker` resource.)

The only Fabric coupling in `gui` is the `@Environment(EnvType.CLIENT)`
annotation on ~14 widget/layout files. Stripped.

- [x] Ported all 38 widget/layout/screen/icon/util/render-state files with
  package rename (`me.roundaround.trove.client.gui.*`). Dropped every
  `@Environment(EnvType.CLIENT)` annotation and the
  `import net.fabricmc.api.{EnvType,Environment}` lines. Client-only loading
  is enforced by the *consumer's* mixin / dist-marker discipline at consume
  time, not by an annotation in Trove's public API (SPEC §2.1).
- [x] Ported all 53 bundled icon/hud PNGs from
  `../roundalib/modules/gui/.../assets/roundalib/textures/gui/sprites/icon/roundalib/`
  to `modules/gui/common/.../assets/trove/textures/gui/sprites/icon/trove/`
  (and the `crosshair-9.png` HUD sprite under `hud/trove/`) — renamed
  namespace per SPEC §1.3.
- [x] Ported gui-related lang entries from
  `../roundalib/modules/core/.../assets/roundalib/lang/en_us.json` to
  `modules/gui/common/.../assets/trove/lang/en_us.json`, with the
  `${modId}.roundalib.*` → `${modId}.trove.*` key rename. (Source file lived
  in RoundaLib's core module but the keys are referenced by gui-module
  classes; Trove relocates them to where their consumers live.)
- [x] **Loader-neutral mixin** rather than per-loader: the
  `GuiGraphicsExtractorAccessor` interface is universal SpongePowered Mixin
  bytecode targeting a Mojang class with no Fabric/NeoForge-specific imports.
  Lives at `me.roundaround.trove.client.gui.mixin.GuiGraphicsExtractorAccessor`
  in `gui/common/`; both `trove-fabric-gui.mixins.json` and
  `trove-neoforge-gui.mixins.json` register it under the same package. SPEC
  §5.4's "lives in `me.roundaround.trove.{loader}.mixin.*`" was written for
  loader-coupled glue — this mixin doesn't qualify.
- [x] **`getScissorStack()` accessor dropped.** `GuiGraphicsExtractor.ScissorStack`
  is package-private in MC 26.1, so a Mixin `@Accessor` returning that type
  fails to compile against the deobfuscated game JAR. Replaced with
  `GuiUtil.peekScissor(GuiGraphicsExtractor)` which uses cached reflection
  (Field + Method, both `setAccessible(true)`). The legacy approach used a
  Loom classtweaker to make `ScissorStack` public; Allay forbids access
  wideners (allay/TASKS.md "Out-of-scope") so reflection is the correct
  Allay-compatible path.
- [x] **NeoForge subproject** registers the same mixin. NeoForge 26.1+ does
  not expose `ScissorStack` natively, so the loader-neutral mixin is the
  uniform answer — resolves SPEC §9 question 1 in the negative (no
  NeoForge-only fast path).
- [x] No inter-module deps (SPEC §5.4 — `gui` does *not* depend on `core` or
  `observables`).

**Validation (2026-05-07):** `./gradlew :modules:gui:fabric:build` and
`:modules:gui:neoforge:build` both BUILD SUCCESSFUL. ProcessAnnotations
reports `0 entrypoints, 1 mixins, 0 injected interfaces` for both loaders
(the one mixin is `GuiGraphicsExtractorAccessor`).

### 2.5 `config` (port effort: medium — needs `core` neutral surface) — COMPLETE

RoundaLib source: `../roundalib/modules/config/src/main/java/me/roundaround/roundalib/config/`
(28 files across `option/`, `value/`, `manage/`, `manage/store/`, `io/`,
`panic/`, plus root-level `ConfigPath`, `ConnectedWorldContext`,
`PendingValueListener`, `SavedValueListener`.)

Four files in this module reference Fabric directly (`ModConfigImpl`,
`WorldScopedFileStore`, `ConnectedWorldContext`, `Panic`). All four go
through `core`'s neutral surface in Trove.

- [x] Ported the 24 Fabric-clean files (`option/*`, `value/*`, `io/*`,
  `panic/IllegalStatePanic`, `panic/IllegalArgumentPanic`, `ConfigPath`,
  `PendingValueListener`, `SavedValueListener`, `manage/store/{ConfigStore,
  FileBackedConfigStore, ReadOnlyFileStore, GameScopedFileStore}`,
  `manage/ModConfig`) with package rename and lang-key namespace rename
  (`${modId}.roundalib.*` → `${modId}.trove.*`). Verified clean.
- [x] **`EnvType` → `Env` swap** in `manage/ModConfigImpl.java` and
  `panic/Panic.java`. The `EnvType envType` field/map and the
  `RegistrationBuilder.envType` field are now `Env`; the
  `FabricLoader.getInstance().getEnvironmentType()` checks become
  `Env.current()`. `Panic.java` dropped the `ModContainer` lookup entirely
  rather than reaching for a neutral identity surface — the modName/issue-
  tracker enrichment was loader-specific dressing on the error message and
  the bare modId is sufficient. The grab-from-package regex was renamed
  `\.roundalib\.config\.panic` → `\.trove\.config\.panic` so the relocated
  package after Allay's Shadow rewrite still resolves the consumer's modId.
- [x] **World-scope wiring pushed into `core`'s `PathAccessor`.** Added a
  loader-neutral world-dir lifecycle event surface to `PathAccessor`:
  `onWorldDirAttached(Runnable)` / `onWorldDirDetached(Runnable)` returning
  `Subscription`, plus `dispatchWorldDirAttached()` /
  `dispatchWorldDirDetached()` for loader-side glue. `FabricPathAccessor`
  dispatches Attached from `onWorldSessionCreating` and Detached from its
  existing `ServerLifecycleEvents.SERVER_STOPPED` handler.
  `NeoForgePathAccessor` dispatches Attached from `onServerStarting` (fed
  by the existing `ServerAboutToStartEvent` bridge) and Detached from
  `onServerStopped`. `WorldScopedFileStore.initializeStore()` now
  subscribes via `PathAccessor.onWorldDir*` instead of reaching into
  Fabric's `ServerLifecycleEvents` and the legacy `ResourceManagerEvents`
  surface. `ConnectedWorldContext.isSinglePlayer()` / `getCurrent()` use
  `Env.current()` instead of `FabricLoader.getInstance().getEnvironmentType()`.
- [x] Both loader subprojects are pass-throughs — `core` already
  bootstrapped the loader-side bits at this layer.
- [x] **Dependencies:** `api(project(":trove-{loader}-core"))` and
  `api(project(":trove-{loader}-observables"))` declared in both loader
  subprojects (SPEC §3.4).
- [x] **Config-side lang file** at
  `modules/config/common/src/main/resources/assets/trove/lang/en_us.json`
  carries `${modId}.trove.gui_alignment.*` and `${modId}.trove.gui_theme.*`
  keys consumed by `value/GuiAlignment` / `GuiAlignmentWithCenter` /
  `GuiTheme`. Allay's `LangFileMerger` (SPEC §5.5 step 1) unions these
  into the consumer's lang file at bundle time.

**Validation (2026-05-07):**
`./gradlew :trove-fabric-config:build :trove-neoforge-config:build
--no-configuration-cache --warning-mode=summary` → BUILD SUCCESSFUL on
both loaders. ProcessAnnotations reports `0/0/0` on both — config has no
entrypoints, mixins, or injected interfaces (it's pure Java + lang
resources; the loader-side world-dir hooks live in `core`).

**Note on project-path layout:** while implementing this phase the
`api(project(":modules:core:fabric"))` declaration triggered a Gradle
"circular dependency on `compileJava`" error caused by sibling
subprojects sharing `Project.name = "fabric"` (= leaf directory name).
Default capability uses `{group}:{project.name}:{version}`, so all twelve
loader subprojects exposed the same module identifier and Gradle's
variant-aware resolution merged any inter-module project dep into
whichever sibling was registered first. Fixed in `settings.gradle.kts`
by including each subproject under a unique flat path
`:trove-{loader}-{module}` (matching its published `mod_id` /
`archivesName`); directory layout is unchanged. Build script references
in `modules/config*/{fabric,neoforge}/build.gradle.kts` use the new
paths. CLI commands likewise: `./gradlew :trove-fabric-config:build`.

### 2.6 `config-gui` (port effort: trivial) — COMPLETE

RoundaLib source: `../roundalib/modules/config-gui/src/main/java/me/roundaround/roundalib/client/gui/`
(13 files across `screen/` and `widget/config/`.)

- [x] Ported all 13 files with package rename
  (`me.roundaround.trove.client.gui.{screen,widget.config}.*`) and
  lang-key namespace rename (`${modId}.roundalib.*` → `${modId}.trove.*`).
  All keys land in the gui or config module's lang file (no new lang
  resources needed for config-gui itself — the screens consume keys
  authored upstream).
- [x] Stripped the one `@Environment(EnvType.CLIENT)` annotation from
  `widget/config/Control.java`'s nested `ControlFactory` interface, plus
  the two corresponding `net.fabricmc.api.{EnvType,Environment}` imports
  (same treatment as Phase 2.4 gui module — client-only loading is the
  consumer's mixin / dist-marker concern, not a Trove public-API
  annotation).
- [x] Both loader subprojects are pass-throughs (SPEC §5.5 — no
  loader-specific glue).
- [x] **Dependencies:** `api(project(":trove-{loader}-config"))`,
  `api(project(":trove-{loader}-gui"))`,
  `api(project(":trove-{loader}-observables"))` declared in both loader
  subprojects (the `core` dep is transitively pulled via `config`).
  Build script wiring landed in the path-rename commit during Phase 2.5.

**Validation (2026-05-07):**
`./gradlew :trove-fabric-config-gui:build :trove-neoforge-config-gui:build
--no-configuration-cache --warning-mode=summary` → BUILD SUCCESSFUL on
both loaders. ProcessAnnotations reports `0/0/0` on both — config-gui
ships no entrypoints, mixins, or injected interfaces, and its classes
load only when the consumer explicitly opens a `ConfigScreen`.

---

## Phase 3 — Cross-cutting wiring — COMPLETE

- [x] **Inter-module dependency declarations** in every loader subproject's
  `build.gradle.kts` match SPEC §3.4 graph: observables/core/network/gui
  declare no inter-module deps; config declares
  `api(project(":trove-{loader}-{core,observables}"))`; config-gui declares
  `api(project(":trove-{loader}-{config,gui,observables}"))` (core comes
  in transitively via config). All declarations use `api(...)` so consumer
  classpaths see the transitive surface.
- [x] **Maven publication aggregator** — root `build.gradle.kts` registers
  `publishAll` depending on every subproject's
  `publishMavenPublicationToRoundaroundMavenRepositoryRepository` task per
  SPEC §7.1. Per-subproject Roundaround-repo tasks are themselves registered
  by Allay's `PublishingConfigurator` only when
  `selfHostedMavenUser` / `selfHostedMavenPass` are set (Allay SPEC §5.8),
  so `publishAll` is a credentialed-only operation by construction.
  `publishToMavenLocal` is the credentials-free path; verified end-to-end
  on `:trove-fabric-config`.
- [x] **Sources jars** — Allay's `JavaPluginExtension.withSourcesJar()`
  fires for every Allay-applied subproject and the `sourcesElements`
  outgoing variant attaches the sources artifact alongside the main jar
  on each Maven publication (SPEC §7.4). `./gradlew build` at the root
  produces 12 `trove-{loader}-{module}-5.0.0+26.1.jar` +
  12 matching `-sources.jar` files under `modules/{module}/{loader}/build/libs/`.
- [x] **Root build + SPEC §2.1 byte-code lint** — `./gradlew build`
  from the repo root: BUILD SUCCESSFUL, 64 actionable tasks, all
  twelve `(module, loader)` pairs assemble, test (NO-SOURCE), and check
  cleanly. Class-level lint walks every binary JAR and confirms
  **414 / 414** classes under `me/roundaround/trove/*` (excluding
  `/fabric/` and `/neoforge/` subpackages) reference zero
  `net/fabricmc.*` / `net/neoforged.*` symbols — the enforceable form
  of SPEC §2.1. Inverse check on the loader-side packages confirms
  5 / 8 loader-glue classes do reference loader APIs (the remaining
  three are simple inner classes that don't reach the loader surface
  directly — expected).

---

## Phase 4 — End-to-end consumer validation — COMPLETE

This catches the "JARs publish but bundling breaks" class of bugs. Required
before tagging v5.0.0.

- [x] **Built a sample Fabric consumer mod** at
  `../allay/examples/trove-bundle-test/` that opts into Trove via
  `allay { library { coordinates = "me.roundaround:trove"; version = "5.0.0";
  local = true; perLoader = true; modules = setOf("config-gui", "network");
  moduleDependencies = ... } }` and references one type from each
  pulled-or-transitive module (`Trove.LOGGER`, `PathAccessor.get()`,
  `Subject.of(...)`, `IntConfigOption.builder(ConfigPath.of(...))`,
  `TrovePacketCodecs.class`, `ConfigScreen.class`).
  Verified Allay:
  - Resolves `trove-fabric-{config-gui, config, gui, observables, network}`
    from Maven Local — six per-module artifacts, transitive closure of the
    requested two driven by the explicit `moduleDependencies` map.
  - Generates `me.roundaround.trove.gen.BundleInfo` into the consumer's
    source set; the relocated copy lands at
    `com/example/trovetest/trove/gen/BundleInfo.class` in the bundled JAR.
  - Relocates `me.roundaround.trove.*` → `com.example.trovetest.trove.*`
    in every bundled class (414 inspected sources are now zero classes
    under `me/roundaround/trove/*` in the consumer JAR).
  - Rewrites `assets/trove/...` → `assets/trovetest/...` for textures
    (53 PNGs verified) and merges all library lang files into a single
    `assets/trovetest/lang/en_us.json` with **70 keys** correctly
    expanded from `${modId}.trove.*` to `trovetest.trove.*`.
  - Strips the library `fabric.mod.json` and library-named `*.mixins.json`
    files from Shadow output; the consumer's own
    `trovetest.trove-fabric-{core,gui}.mixins.json` survive with their
    `package` field rewritten to `com.example.trovetest.trove.{fabric,
    client.gui}.mixin`.
  - Writes the consumer's `fabric.mod.json` with the relocated mixin-
    config references.

  Two upstream Allay bugs surfaced and were fixed during this validation:
  the bundle config wasn't on `compileClasspath` (so the consumer's
  source couldn't resolve library types — fixed by also adding each
  per-module coord to `compileOnly`), and Shadow's library-specific
  excludes ran globally rather than against bundle-sourced files only
  (so the consumer's mod manifest, relocated mixin configs, and
  generated BundleInfo were silently stripped from the JAR — fixed by
  feeding the bundle through `from(bundle, copySpec -> copySpec.exclude(...))`).
  A third Allay bug — `LangFileMerger` only expanding `${name}` tokens
  in lang VALUES, not KEYS — was fixed in the same session.
- [x] **NeoForge consumer covered by `../examplemod/neoforge`.** That
  subproject opts into Trove via the same
  `library { coordinates = "me.roundaround:trove"; version = "5.0.0";
  local = true; perLoader = true; modules = setOf("config-gui");
  moduleDependencies = ... }` block (config-gui closes transitively to
  config + gui + observables + core, five `trove-neoforge-*` per-module
  artifacts), and the bundled `examplemod-0.1.0+26.1.jar` was inspected
  against the same contract surface as the Fabric one:
  - Relocates 203 classes under `com.example.examplemod.trove.*`; zero
    `me.roundaround.trove.*` leakage.
  - Merges Trove's lang into a single
    `assets/examplemod/lang/en_us.json` (70 keys, all
    `examplemod.trove.*`, zero unexpanded `${modId}` placeholders).
  - Renames `trove-neoforge-gui.mixins.json` →
    `examplemod.trove-neoforge-gui.mixins.json` and rewrites its
    `package` field to `com.example.examplemod.trove.client.gui.mixin`.
    (NeoForge-side core has no mixins, so only one Trove-origin config
    appears versus Fabric's two — the consumer's own
    `examplemod.com_example_examplemod_mixin.mixins.json` ships
    alongside on both loaders.)
  - Strips Trove's `META-INF/neoforge.mods.toml`; only the consumer's
    own `[[mods]] modId = "examplemod"` manifest remains.
  - Allay's NeoForge `runClient` task is configured correctly via the
    A2 userdev-runs path (verified statically — a live launch is
    OpenGL-required and lives in `scripts/maintainer-smoke.md`).
- [x] **Coexistence (SPEC §6.5) — static evidence.** The two consumer
  mods that currently bundle Trove,
  `../allay/examples/trove-bundle-test/` (modId `trovetest`) and
  `../examplemod/` (modId `examplemod`), publish into disjoint
  relocated namespaces:
  `com.example.trovetest.trove.*` vs.
  `com.example.examplemod.trove.*`. Same goes for the bundled assets
  (`assets/trovetest/...` vs. `assets/examplemod/...`) and the
  per-consumer mixin config filenames
  (`trovetest.trove-fabric-*.mixins.json` vs.
  `examplemod.trove-fabric-*.mixins.json`). The JVM classloader can
  load both JARs in one runtime without symbol collision by
  construction. The runtime smoke (drop both JARs into one MC mod
  folder, launch, both mod-list entries appear) is OpenGL-required and
  stays a maintainer-only step in `scripts/maintainer-smoke.md`.

---

## Out of scope for v5.0.0

Per SPEC §9, none of these block v5.0.0:

- Quilt or other third-loader support.
- Cross-loader integration testing in CI (per-subproject `build` is the
  contract).
- Migration guide for consumer mods coming from RoundaLib.
- ABI-stability commitment across v5.x patch releases.

These can be tracked separately; do not bundle them into the v5.0.0 milestone.
