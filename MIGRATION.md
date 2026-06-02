# Migrating from RoundaLib

This guide walks a consumer mod through upgrading from legacy
[**RoundaLib**](../roundalib/) to **Trove**, the v1.0.0 successor.
Both libraries cover the same feature surface — config management,
observables, GUI primitives, networking, config-GUI screens — but
the consumption shape, build plugin, and a small set of API contracts
differ.

If you're starting a new mod from scratch, skip this guide; read
[`README.md`](README.md) instead. This document only covers
migration mechanics.

> **Scope:** this guide covers a Fabric-only consumer (the legacy
> RoundaLib's only supported loader) moving to Trove on Fabric.
> Adding NeoForge / Forge axes after the migration is a separate
> follow-up — see [`../examplemod/`](../examplemod/) for the
> multi-loader template.

## At a glance

| Aspect | RoundaLib | Trove |
|---|---|---|
| Gradle plugin | `roundalib-gradle` (Loom-backed) | `me.roundaround.allay` (no Loom; Allay owns Mojang artifacts, run configs, manifest population, library bundling) |
| Minecraft target | 1.20.x – 26.0.x | **26.1+ only** (official Mojang mappings; no Yarn/intermediary layer) |
| Loader support | Fabric only | Fabric, NeoForge, Forge (co-equal v1 targets) |
| Library identity | `roundalib { library { modules.addAll(...) } }` DSL block | `library_id=me.roundaround:trove` property + `troveBundle(...)` Maven coords on the auto-registered configuration |
| Consumption | Sources-shaded *or* per-module project deps | Binary JAR only, relocated into the consumer's namespace by Allay at JAR-assembly time |
| Module list | Enum constants (`LibModule.CONFIG`, `LibModule.GUI`, …) declared in DSL | Standard Gradle `troveBundle("me.roundaround:trove-{module}")` deps |
| Inter-module graph | Implicit from the enum | Resolved transitively from each module's published POM |
| Local-only resolution | `library.local = true` flag in DSL | Standard Gradle `exclusiveContent { … mavenLocal() … }` in the consumer's `repositories { … }` |
| Package root | `me.roundaround.roundalib.*` | `me.roundaround.trove.*` |
| Asset namespace | `assets/roundalib/…` | `assets/trove/…` (Allay rewrites this to `assets/{modId}/…` at bundling time) |
| Mixin configs | `roundalib.mixins.json`, `roundalib-gui.mixins.json` | `trove-{loader}-{module}.mixins.json` per loader subproject (Allay rewrites these into the consumer's namespace at bundling time) |

## Step 1 — Swap the Gradle plugin

In your consumer mod's `build.gradle.kts`, replace the
`roundalib-gradle` plugin with `me.roundaround.allay`:

```diff
 plugins {
-  id("roundalib-gradle") version "2.0.0"
+  id("me.roundaround.allay") version "x.y.z"
 }
```

The Allay plugin is published to the same Roundaround Maven that
served `roundalib-gradle`. Add the repo to your `settings.gradle.kts`
under `pluginManagement` if your mod isn't already pulling it:

```kotlin
pluginManagement {
    repositories {
        gradlePluginPortal()
        maven {
            name = "RoundaroundMaven"
            url = uri("https://maven.rnda.dev/releases/")
        }
    }
}
```

For local iteration against a snapshot, add `mavenLocal()` to that
list as well — same pattern RoundaLib consumers used.

## Step 2 — Declare the library identity

RoundaLib's library was implicit. Trove's library identity is
declared via a single property in your `gradle.properties`:

```diff
 group_id=me.roundaround
 mod_id=mymod
 mod_version=1.6.1
 minecraft_version=26.1
 loader_version=0.18.5
 fabric_version=0.144.3
+library_id=me.roundaround:trove
```

The presence of `library_id` is what tells Allay to create the
`troveBundle` Gradle configuration at plugin-apply (the part before
`Bundle` is the artifact ID `trove`, derived from `library_id`).

## Step 3 — Replace the `roundalib { … }` DSL block

The legacy block had three knobs: `version`, `modules`, and `local`.
Each maps to a different shape under Trove + Allay:

```diff
-import me.roundaround.gradle.extension.library.LibModule
-
-roundalib {
-  library {
-    local = true
-    version = "4.0.0"
-    modules.addAll(LibModule.CORE, LibModule.GUI, LibModule.CONFIG, LibModule.CONFIG_GUI, LibModule.OBSERVABLES)
-  }
-}
+allay {
+  library {
+    version.set("1.0.0")   // pins trove-bom on troveBundle, so per-module deps stay version-less
+    perLoader.set(true)    // resolves trove-{module} → trove-{loader}-{module} at resolution time
+  }
+}
+
+dependencies {
+  troveBundle("me.roundaround:trove-config-gui")
+  troveBundle("me.roundaround:trove-observables")
+  // Don't list `core` / `gui` / `config` explicitly — they flow as
+  // transitive deps from each top-level module's published POM.
+}
+
+// Replaces `library.local = true`. Pins me.roundaround:trove-* to
+// Maven Local (so the locally-published version wins over any
+// cached or remote one) without letting mavenLocal shadow unrelated
+// deps. Drop this block once you're consuming a real release.
+repositories {
+  exclusiveContent {
+    forRepository { mavenLocal() }
+    filter { includeModuleByRegex("me\\.roundaround", "trove(-.+)?") }
+  }
+}
```

Notes:

- **Modules become Gradle deps.** RoundaLib's `LibModule` enum is
  gone. Each Trove module is an ordinary Maven artifact
  (`me.roundaround:trove-{module}`) declared on the `troveBundle`
  configuration. Only declare the *top-level* modules your code
  imports; transitive ones flow from POMs.
- **`perLoader = true`** is the right setting for a Trove consumer
  on any Trove-supported loader. Trove publishes
  `trove-{loader}-{module}` artifacts per loader axis; this flag
  rewrites the consumer-declared coord to pick the active loader's
  variant automatically. (Set `false` only for a hypothetical
  loader-neutral library that publishes a single axis.)
- **`library.local = true` is retired.** Repository pinning is
  the consumer's responsibility, expressed in vanilla Gradle. The
  `exclusiveContent` carve-out above is what the retired flag
  registered internally; bringing it into the consumer's
  `build.gradle.kts` makes the intent visible at the site where
  Maven Local actually matters.

After this change, Trove's binary JARs are pulled in, scanned, and
folded into your mod's namespace by Allay at JAR-assembly time —
the consumer's compile classpath, generated manifest, and merged
lang/mixin configs are all populated from the binary, with no
extraction into your source set.

## Step 4 — Code changes

The single biggest code change is the package rename. Every import
referring to RoundaLib internals needs updating:

```diff
-import me.roundaround.roundalib.config.option.ConfigOption;
-import me.roundaround.roundalib.client.gui.layout.linear.LinearLayoutWidget;
-import me.roundaround.roundalib.observable.Observable;
+import me.roundaround.trove.config.option.ConfigOption;
+import me.roundaround.trove.client.gui.layout.linear.LinearLayoutWidget;
+import me.roundaround.trove.observable.Observable;
```

The internal package hierarchies (`config.option`, `client.gui.layout.linear`, `observable`, …) carry over from RoundaLib unchanged — only the top-level `roundalib` → `trove` swap is required for the bulk of the rename.

The class names and shapes inside each module are largely unchanged
between RoundaLib v4.x and Trove v1.0.0 — the rename is mechanical
for the bulk of the API. A short list of *actual* breaking changes
that need attention follows; for the full enumeration see
[`SPEC.md` §8](SPEC.md).

### Replaced events

RoundaLib exposed Fabric-API event types directly on its public
surface. Trove abstracts these behind loader-neutral interfaces:

| RoundaLib (Fabric API directly) | Trove (loader-neutral) |
|---|---|
| `MinecraftClientEvents.ON_*` | `me.roundaround.trove.event.ClientLifecycle` |
| `ScreenInputEvent` | `me.roundaround.trove.event.ScreenInput` |
| `ResourceManagerEvents.*` | (no direct replacement; consumer registers via its loader's API) |

The new types accept lambdas with the same shape (the abstraction
is mechanical — `ClientLifecycle.onStarted(client -> { … })`); the
callsite changes are typically a one-line rename per registration.

### Removed: `RoundaLib implements ModInitializer`

The legacy `me.roundaround.roundalib.RoundaLib` class was a Fabric
`ModInitializer` and surfaced publicly. Consumer code occasionally
referenced it (e.g. for the embedded logger). In Trove, the
loader-side bootstrap is internal — each per-loader subproject has
its own non-public entrypoint class. Replace any public reference
with a direct call to your own logger / a Trove utility:

```diff
-import me.roundaround.roundalib.RoundaLib;
-RoundaLib.LOGGER.info("…");
+org.slf4j.LoggerFactory.getLogger("mymod").info("…");
```

### Moved: `BuiltinResourcePack`

The helper survived but moved package + grew a loader-neutral
contract that works on Fabric, NeoForge, and Forge identically:

```diff
-import me.roundaround.roundalib.util.BuiltinResourcePack;
+import me.roundaround.trove.resource.BuiltinResourcePack;
+import me.roundaround.trove.resource.PackActivation;
```

The 3-arg overload signature is unchanged (still
`register(modId, packId, packName)`, still defaulting to
`forceVersionCompat=true`). The 4th param on the long-form overload
was `boolean forceVersionCompat` in RoundaLib; in Trove it's
`PackActivation activation` followed by `boolean forceVersionCompat`,
matching how all three loaders model pack selection (NORMAL /
DEFAULT_ENABLED / ALWAYS_ENABLED):

```diff
-BuiltinResourcePack.register(MOD_ID, "dark-ui", Component.translatable("..."), true);
+BuiltinResourcePack.register(MOD_ID, "dark-ui", Component.translatable("..."), PackActivation.NORMAL, true);
```

The return type also changed from `boolean` to `void` — the call
no longer returns a synchronous success flag because NeoForge / Forge
don't register until their `AddPackFindersEvent` fires later in the
lifecycle. Failure to locate the mod container or the pack folder is
logged via Trove's logger and the registration is silently skipped;
consumers that depended on the boolean return for branching need to
verify success some other way (e.g. log inspection or a pack
selection-screen check).

Pack contents continue to live at `resourcepacks/<packId>/` inside
the mod JAR — the Fabric convention. The NeoForge / Forge bridges
build the `Pack` object manually rather than using NeoForge's
`AddPackFindersEvent#addPackFinders` helper (which would assume
`<packId>/` at the JAR root) so the JAR layout stays uniform across
loaders.

`shouldForceVersionCompat(String id)` carries over verbatim — the
loader-neutral `ResourcePackProfileMixin` (shipped in `trove-common`)
reads from the same `FORCED_IDS` set the `register(...)` call writes
into.

### Class-tweakers vs accessor mixins

RoundaLib's `gui` module shipped a `roundalib-gui.classtweaker`
file (FabricLoom's classtweaker format). Trove handles the
equivalent need via accessor mixins, registered from each loader's
mixin config. If your mod was relying on the legacy classtweaker
to expose package-private vanilla state, you'll need to either:

1. Use Trove's equivalent accessor mixin (look for
   `*Accessor` classes under `me.roundaround.trove.client.gui.mixin`).
2. Add your own accessor mixin in your mod's mixin config.

Most consumers won't hit this — the classtweaker was a
GUI-internals affordance, not a public API surface.

## Step 5 — Verify

```sh
./gradlew --refresh-dependencies build
```

The build should compile, run `processAnnotations`, populate your
mod manifest, and produce a relocated JAR under `build/libs/`. The
relocated namespace is `{groupId}.{modId}.trove.*` (e.g.
`me.roundaround.mymod.trove.config.ConfigOption`) — your *source*
still imports `me.roundaround.trove.*`, Allay handles the relocation
at JAR-assembly time so two consumer mods bundling different Trove
versions never collide in a shared JVM.

If `processAnnotations` reports unresolved imports, the legacy
`roundalib` references in your source are the most likely cause —
grep `me.roundaround.roundalib` and continue the rename pass.

## Adding NeoForge or Forge after migration

This is a separate, larger change with its own tracking under
[workspace `TASKS.md`](../claude-workdir/TASKS.md) / .
The short version: convert your single-project layout into a
multi-subproject layout with `fabric/`, `neoforge/`, `forge/`, and
a non-project `common/` source folder that each loader subproject's
`build.gradle.kts` adds via `srcDir`. The
[`../examplemod/`](../examplemod/) is the worked template — it
exercises every Trove module on all three loaders, with the same
umbrella `allay {}` block once and per-loader subprojects carrying
only loader-specific config.

## Reference

- [`SPEC.md` §8](SPEC.md) — full enumeration of removed/replaced
  features from RoundaLib, including the rationale for each
  removal.
- [`SPEC.md` §1.3](SPEC.md) — the rename map (group / package /
  asset namespace / mixin config naming).
- [`README.md`](README.md) — Trove's consumer-facing overview.
- [`../allay/README.md`](../allay/README.md) — the Gradle plugin
  that builds Trove and bundles it into consumer mods. The
  `library_id` / `troveBundle` / `library { … }` mechanics live
  in Allay, not Trove.
- [`../examplemod/`](../examplemod/) — multi-loader integration
  example. Use it as a structural template if you're going
  Fabric → multi-loader as part of the migration.
- [`../roundalib/`](../roundalib/) — the legacy predecessor, kept
  read-only for reference. Look here if you need to compare a
  specific legacy class against its Trove counterpart.
