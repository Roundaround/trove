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

- [ ] **Land Allay's library-identity parameterization.** RoundaLib's
  `../roundalib/ALLAY_CHANGES.md` enumerates the exact substitutions
  required: `library.coordinates` DSL field, identity threaded through
  bundle-config name / Shadow relocate / asset rewrite / `BundleInfo` FQN /
  lang merge / mixin merge. Without this, Allay can only bundle as
  `me.roundaround:roundalib`. Required for Trove's Fabric axis. (See SPEC
  §6.1.)
- [ ] **Land Allay's `library.perLoader` flag.** Adds the `{loader}` segment
  to resolved coordinates so Allay can fetch `trove-fabric-{module}` instead
  of `trove-{module}`. Required for any Trove axis. (See SPEC §3.3, §6.3.)
- [ ] **Replace Allay's hardcoded `LibModule` enum** with a declarative
  graph (Option A in `../roundalib/ALLAY_CHANGES.md` §3) or library-side
  metadata. Trove's module dependency graph (SPEC §3.4) gets supplied by the
  consumer's DSL or by Trove's own metadata.
- [ ] **Land Allay's first-class NeoForge support** — manifest format
  recognition (`META-INF/neoforge.mods.toml`), main-class catalog,
  mixin-config discovery (NeoForge uses `mixinConfigs` in the TOML, not a
  top-level `mixins` array). Required only for Trove's NeoForge axis;
  Trove can ship Fabric-only first.

The Fabric axis can be released ahead of NeoForge support. Tracking these
with a clear "blocked-on-Allay" label avoids stalling Trove work that
doesn't depend on them.

---

## Phase 1 — Repo skeleton

Goal: `./gradlew projects` lists the twelve `(module, loader)` subprojects
and `./gradlew help` works at every subproject. No Java compiled yet.

- [ ] **Root `gradle.properties`** carries the shared identity per SPEC §4.2:
  `group_id=me.roundaround`, `mod_version=5.0.0`, `minecraft_version=26.1`.
  Fabric and NeoForge `loader_version` values live in their respective
  subprojects' `gradle.properties`, not the root.
- [ ] **`settings.gradle.kts`** registers all twelve subprojects with paths
  `modules/{module}/{loader}/`, names `:modules:{module}:{loader}`. Add the
  Allay plugin repository to `pluginManagement.repositories`. Use
  `rootProject.name = "trove"` (already set).
- [ ] **Root `build.gradle.kts`** stays empty of conventions — Allay is not
  applied at the root (SPEC §3.1). Add a `publishAll` aggregator task that
  depends on every subproject's
  `publishMavenPublicationToRoundaroundMavenRepositoryRepository` (SPEC §7.1).
- [ ] **`gradle/libs.versions.toml`** declares the Allay plugin version, the
  Mojang/Fabric/NeoForge platform versions, and any shared library deps
  (e.g. `org.yaml:snakeyaml`, JSONC parser used by `config`). Trove introduces
  no fabric-loom or NeoGradle entries.
- [ ] **Per-subproject scaffolding** — for each `{module}` × `{fabric, neoforge}`:
  - `modules/{module}/{loader}/build.gradle.kts` applying
    `id("me.roundaround.allay")`, calling `allay { configureForLibrary() }`,
    and source-merging `../common/src/main/{java,resources}/` per SPEC §4.1.
  - `modules/{module}/{loader}/gradle.properties` with `mod_id =
    trove-{loader}-{module}` and `loader_version = …` (SPEC §4.2).
  - Empty `modules/{module}/common/src/main/{java,resources}/` directories.
- [ ] **Hand-authored loader manifests** for each subproject (SPEC §4.4):
  - Fabric: `modules/{module}/fabric/src/main/resources/fabric.mod.json`
    declaring `id = trove-fabric-{module}`, dependencies on Fabric loader
    + MC 26.1+, the mixin config files the module ships, and (for `core` /
    others with bootstrap glue) the `main`/`client` entrypoint.
  - NeoForge: `modules/{module}/neoforge/src/main/resources/META-INF/neoforge.mods.toml`
    with the equivalent for NeoForge 26.1+. These manifests are stripped by
    Allay at consumer build time — they exist only for standalone dev.
- [ ] **`me.roundaround.trove.gen.BundleInfo` stub** in
  `modules/core/common/src/main/java/me/roundaround/trove/gen/BundleInfo.java`,
  with `MOD_ID`, `GROUP_ID`, `VERSION`, `MINECRAFT_VERSION`, `FULL_VERSION`
  static fields. Required so all modules compile standalone; Shadow excludes
  it from bundled output (SPEC §6.4 step 2). Only `core` needs the stub —
  other modules can transitively reference it through `core`.

**Validation:** `./gradlew projects` lists all twelve, `./gradlew :modules:observables:fabric:help` succeeds.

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

### 2.1 `observables` (port effort: trivial)

RoundaLib source: `../roundalib/modules/observables/src/main/java/me/roundaround/roundalib/observable/`
(11 files: `Observable`, `Subject`, `Computed`, `Subscription`, `Mapper`,
`Tuple`, `Observer`, plus `*Impl` siblings.)

- [ ] Port all 11 files with package rename. **No Fabric or Mojang imports
  exist** in this module — verify with `grep -r 'fabricmc\|mojang\|net.minecraft' .`
  after porting; result must be empty.
- [ ] Both `fabric/` and `neoforge/` subprojects are pure pass-throughs with
  no glue, no mixins, no manifest entrypoint beyond a stub. They exist only
  to satisfy the single-loader-per-consumer rule (SPEC §3.5, §5.2). Bytecode
  in both artifacts is identical.
- [ ] No inter-module deps.

### 2.2 `core` (port effort: largest rewrite)

RoundaLib source: `../roundalib/modules/core/src/main/java/me/roundaround/roundalib/`
(11 files across `event/`, `mixin/`, `util/`, plus `RoundaLib.java`.)

The legacy `core` is fully entangled with Fabric — `ModInitializer`,
`FabricLoader`, Fabric `Event<T>`, `EnvType`. The **public** Trove `core`
must expose only the loader-neutral surface from SPEC §5.1; everything
loader-specific gets pushed down into the per-loader subproject.

**Common (loader-neutral) surface to author from scratch (SPEC §5.1):**

- [ ] `me.roundaround.trove.Trove` — `LOGGER` + version constants only. No
  `implements ModInitializer` (this was `RoundaLib.java`'s legacy shape).
- [ ] `me.roundaround.trove.util.PathAccessor` — interface (or abstract
  class) with `getGameDir()`, `getConfigDir()`, `getModConfigFile(...)`,
  `getPerWorldModConfigFile(...)`, etc. Plus a `bootstrap(impl)` static
  registration point invoked only from loader subprojects. The legacy
  `ConfigFormat` enum can move with it. RoundaLib's `PathAccessor` is the
  reference for the method shape; the implementation moves to per-loader.
- [ ] `me.roundaround.trove.env.Env` — `enum { CLIENT, SERVER }` plus
  `Env.current()` and a `bootstrap(...)` registration point. Replaces every
  `EnvType` / `Dist` reference downstream.
- [ ] `me.roundaround.trove.event.ClientLifecycle` — neutral subscription API
  for `onStart` / `onTick` / `onResourceReload`. RoundaLib's
  `MinecraftClientEvents` and `ResourceManagerEvents` collapse into this.
  Don't expose Fabric's `Event<T>` type — just `subscribe(...)` returning a
  `Subscription` (reuse `observables.Subscription` so consumers have one type).
- [ ] `me.roundaround.trove.event.ScreenInput` — neutral keyboard/mouse
  callback registration. RoundaLib's `ScreenInputEvent` is the reference.
- [ ] `me.roundaround.trove.util.LoggerOutputStream` — port verbatim;
  loader-neutral.

**Fabric-side glue (`modules/core/fabric/src/main/java/me/roundaround/trove/fabric/`):**

- [ ] `TroveFabricEntrypoint implements ModInitializer` (Fabric's own type;
  fine here because this lives in the fabric subproject). On
  `onInitialize()`: bootstrap `Env`, bootstrap `PathAccessor` (Fabric impl
  using `FabricLoader.getInstance()`), wire `ClientLifecycle` to Fabric's
  `ClientLifecycleEvents` / `ClientTickEvents`, wire `ScreenInput` to Fabric's
  screen-event hook (or a mixin). Wire world-scoping setup
  (`ServerLifecycleEvents.SERVER_STOPPED`, etc.) into `PathAccessor`.
- [ ] Port the Fabric mixins from `../roundalib/modules/core/src/main/java/me/roundaround/roundalib/mixin/`
  (`MinecraftMixin`, `PackMixin`, `ScreenMixin`, `ServerPacksSourceMixin`)
  into `me.roundaround.trove.fabric.mixin.*`, repointing their callbacks at
  the new neutral event surface instead of `MinecraftClientEvents` etc.
  Author `trove-fabric-core.mixins.json` under `src/main/resources/`.
- [ ] `fabric.mod.json` declares the entrypoint and the mixin config path.

**NeoForge-side glue (`modules/core/neoforge/src/main/java/me/roundaround/trove/neoforge/`):**

- [ ] Equivalent NeoForge entrypoint (`@Mod` annotation or
  `IModEntryPoint` per 26.1+ NeoForge). Same bootstrap responsibilities as
  Fabric — `Env`, `PathAccessor`, `ClientLifecycle`, `ScreenInput` — using
  NeoForge's `IEventBus` lifecycle events and `ScreenEvent` hooks. Mixins
  only if NeoForge doesn't expose the equivalent hooks natively.
- [ ] `META-INF/neoforge.mods.toml` declares the mod and any mixin configs.

**Removed (do not port, per SPEC §8):**

- [ ] `BuiltinResourcePack` — uses Fabric's resource-pack registration API.
  Removed entirely. Consumer mods register resource packs through their own
  loader.
- [ ] Any direct `net.fabricmc.api.ModInitializer` reference in
  `me.roundaround.trove.*`. Loader-side only.

**Dependencies:** none on other Trove modules.

### 2.3 `network` (port effort: trivial)

RoundaLib source: `../roundalib/modules/network/src/main/java/me/roundaround/roundalib/network/`
(3 files: `RoundaLibPacketCodecs`, `request/RequestTracker`, `request/ServerRequest`.)

- [ ] Port all 3 with package rename. Rename `RoundaLibPacketCodecs` →
  `TrovePacketCodecs`. **No Fabric imports exist** — verify with grep.
- [ ] Both loader subprojects are bytecode-identical pass-throughs (same as
  `observables`). No mixins, no glue.
- [ ] No inter-module deps.

### 2.4 `gui` (port effort: medium — Mojang-heavy, light Fabric-coupling)

RoundaLib source: `../roundalib/modules/gui/src/main/java/me/roundaround/roundalib/client/gui/`
(36 files across `layout/`, `widget/`, `screen/`, `icon/`, `util/`,
`render/state/`, plus the `mixin/GuiGraphicsExtractorAccessor` and
`roundalib-gui.classtweaker`.)

The only Fabric coupling in `gui` is the `@Environment(EnvType.CLIENT)`
annotation on roughly 18 widget/layout files. Strip it.

- [ ] Port all 36 widget/layout/screen/icon/util/render-state files with
  package rename (`me.roundaround.trove.client.gui.*`). For each one, **drop**
  the `@Environment(EnvType.CLIENT)` annotation and the
  `import net.fabricmc.api.{EnvType,Environment}` lines. Client-only loading
  is enforced by the *consumer's* mixin / dist-marker discipline at consume
  time, not by an annotation in Trove's public API (SPEC §2.1).
- [ ] Port the bundled icon assets from
  `../roundalib/assets/` → `modules/gui/common/src/main/resources/assets/trove/textures/gui/sprites/icon/trove/*.png`
  (renamed namespace per SPEC §1.3).
- [ ] **Fabric:** port `GuiGraphicsExtractorAccessor` to
  `me.roundaround.trove.fabric.mixin.GuiGraphicsExtractorAccessor`. Port the
  `roundalib-gui.classtweaker` to `trove-fabric-gui.classtweaker` (or replace
  with the Fabric-26.1 access-widener equivalent if classtweaker isn't in use
  there). Author `trove-fabric-gui.mixins.json`.
- [ ] **NeoForge:** check whether NeoForge 26.1+ exposes
  `GuiGraphicsExtractor$ScissorStack` natively. If yes, the NeoForge subproject
  has no mixin/accessor at all. If no, author the equivalent NeoForge accessor
  declaration. (SPEC §9 question 1 explicitly defers this.)
- [ ] No inter-module deps (SPEC §5.4 — `gui` does *not* depend on `core` or
  `observables`).

### 2.5 `config` (port effort: medium — needs `core` neutral surface)

RoundaLib source: `../roundalib/modules/config/src/main/java/me/roundaround/roundalib/config/`
(28 files across `option/`, `value/`, `manage/`, `manage/store/`, `io/`,
`panic/`, plus root-level `ConfigPath`, `ConnectedWorldContext`,
`PendingValueListener`, `SavedValueListener`.)

Four files in this module reference Fabric directly (`ModConfigImpl`,
`WorldScopedFileStore`, `ConnectedWorldContext`, `Panic`). All four go
through `core`'s neutral surface in Trove.

- [ ] Port the 24 Fabric-clean files (`option/*`, `value/*`, `io/*`,
  `panic/IllegalStatePanic`, `panic/IllegalArgumentPanic`, `ConfigPath`,
  `PendingValueListener`, `SavedValueListener`, `manage/store/{ConfigStore,
  FileBackedConfigStore, ReadOnlyFileStore, GameScopedFileStore}`,
  `manage/ModConfig`) with package rename only.
- [ ] **Required edits — replace `EnvType` with `Env`:**
  - `manage/ModConfigImpl.java` — replace
    `protected EnvType envType` and the per-option `HashMap<ConfigPath, EnvType>`
    with `Env`. Replace
    `FabricLoader.getInstance().getEnvironmentType()` with `Env.current()`.
    Replace `ModContainer` lookups (used for version metadata) with whatever
    Trove's neutral identity surface ends up being — likely
    `BundleInfo.MOD_ID` for Trove itself, or remove the lookup if it was
    only ever consumer-mod-facing.
  - `panic/Panic.java` — same `Env` swap.
- [ ] **Required edits — push world-scope wiring into `core`:**
  - `ConnectedWorldContext.java` and `manage/store/WorldScopedFileStore.java`
    use Fabric's `ServerLifecycleEvents`. Move that wiring into `core`'s
    Fabric and NeoForge subprojects (which call into a neutral
    `WorldContextHost` that `config` exposes), or expose a neutral subscription
    on `PathAccessor` that `WorldScopedFileStore` uses.
- [ ] Both loader subprojects are otherwise pass-throughs — `core` already
  bootstrapped the loader-side bits at this layer.
- [ ] **Dependencies:** `core`, `observables`. Declare both as
  `api(":modules:{module}:{loader}")` (SPEC §3.4) so the consumer sees them
  on its compile classpath.

### 2.6 `config-gui` (port effort: trivial)

RoundaLib source: `../roundalib/modules/config-gui/src/main/java/me/roundaround/roundalib/client/gui/`
(13 files across `screen/` and `widget/config/`.)

- [ ] Port all 13 with package rename. Strip the one Fabric reference in
  `Control.java` (likely an `@Environment(EnvType.CLIENT)` annotation —
  same treatment as `gui`).
- [ ] Both loader subprojects are pass-throughs (SPEC §5.5 — no
  loader-specific glue).
- [ ] **Dependencies:** `config`, `gui`, `observables`. Transitively pulls
  `core`.

---

## Phase 3 — Cross-cutting wiring

- [ ] **Inter-module dependency declarations** in every loader subproject's
  `build.gradle.kts` per SPEC §3.4 (graph above). Use `api(...)` so consumers
  see the transitive surface.
- [ ] **Maven publication aggregator** — `publishAll` task at the repo root
  fanning out to all twelve subproject publications (SPEC §7.1).
  `selfHostedMavenUser` / `selfHostedMavenPass` come from Allay's standard
  property reading (Allay SPEC §5.8).
- [ ] **Sources jars** — confirm Allay's `withSourcesJar()` is producing
  per-subproject sources JARs and they're attached to each Maven publication
  (SPEC §7.4).
- [ ] **CI/local validation script** — `./gradlew build` from the root
  produces twelve binary JARs + twelve sources JARs + zero "obfuscated MC"
  artifacts. Verify no Trove JAR contains `net.fabricmc.*` or
  `net.neoforged.*` references in classes under `me/roundaround/trove/`
  (only under `me/roundaround/trove/{fabric,neoforge}/`). This is the
  enforceable form of SPEC §2.1.

---

## Phase 4 — End-to-end consumer validation

This catches the "JARs publish but bundling breaks" class of bugs. Required
before tagging v5.0.0.

- [ ] **Build a sample Fabric consumer mod** that depends on Trove via
  `allay { library { coordinates = "me.roundaround:trove"; perLoader = true;
  modules.set(setOf("config-gui", "network")) } }` and uses at least one type
  from each pulled module. Verify Allay:
  - Resolves `trove-fabric-{config-gui, config, gui, observables, network}`.
  - Generates `me.roundaround.trove.gen.BundleInfo` into the consumer's
    source set with the consumer's identity.
  - Relocates `me.roundaround.trove.*` →
    `{consumerGroup}.{consumerModId}.trove.*` in the bundled JAR.
  - Rewrites `assets/trove/lang/*.json` → `assets/{consumerModId}/lang/*.json`
    with `${modId}` token expansion.
  - Strips the library `fabric.mod.json` from Shadow output and folds Trove's
    mixin configs into the consumer's manifest with the relocated package
    field.
- [ ] **Build a sample NeoForge consumer mod** doing the equivalent (only
  after Phase 0's NeoForge support lands).
- [ ] **Coexistence test** — two consumer mods bundling Trove `5.0.0` load
  in the same client instance without classpath collision (SPEC §6.5).

---

## Out of scope for v5.0.0

Per SPEC §9, none of these block v5.0.0:

- Quilt or other third-loader support.
- Cross-loader integration testing in CI (per-subproject `build` is the
  contract).
- Migration guide for consumer mods coming from RoundaLib.
- ABI-stability commitment across v5.x patch releases.

These can be tracked separately; do not bundle them into the v5.0.0 milestone.
