# Trove

A shared library for Minecraft mods on **Minecraft 26.1+**, consumed as a binary JAR and folded into the consumer mod's namespace by [Allay](../allay/README.md)'s library-bundling pipeline. Trove is the successor to [RoundaLib](../roundalib/) — re-architected from scratch around official Mojang mappings, loader-agnostic public APIs, and binary-only consumption.

> **Status:** v5.0.0-candidate. All six modules ship on Fabric, NeoForge, and Forge — eighteen `(module, loader)` artifacts plus a BOM, end-to-end validated through [`../examplemod/`](../examplemod/). Outstanding work tracked in the workspace [`TASKS.md`](../claude-workdir/TASKS.md) under `TR-NNN`.

## Modules

| Module | Purpose | Inter-module deps |
|---|---|---|
| `core` | Cross-cutting utilities + adapters: `PathAccessor`, `LoggerOutputStream`, `Env` (replaces `EnvType`/`Dist`), `ClientLifecycle`, `ScreenInput` | — |
| `observables` | Reactive `Observable<T>` / `Subject<T>` / `Computed<T>` primitives | — |
| `config` | Typed `ConfigOption<T>` model, file-backed stores (game- + world-scoped), JSON/JSONC/Properties/YAML/TOML serializers, pending/saved listeners, `Panic` handling | `core`, `observables` |
| `gui` | Layout primitives (`LinearLayoutWidget`, `ThreeSectionLayoutWidget`, `GridWidget`, …), widgets, icon sprites, `BaseScreen` scaffolding | — |
| `config-gui` | Editor screens + controls (`ConfigScreen`, `IntSliderControl`, `EnumCycleControl`, …) for `ModConfig` instances | `config`, `gui`, `observables` |
| `network` | Packet codec utilities (`TrovePacketCodecs`), request/response correlation (`RequestTracker`) | — |

Each module publishes once per loader: `me.roundaround:trove-{fabric,neoforge,forge}-{module}` — eighteen JAR artifacts plus a POM-only `me.roundaround:trove-bom` pinning the matching versions.

Full public-API enumeration in [`SPEC.md`](SPEC.md) §5.

## Architectural commitments

These rules override everything else ([`SPEC.md`](SPEC.md) §2):

1. **No loader types in the public API.** `net.fabricmc.*`, `net.neoforged.*`, `net.minecraftforge.*`, `EnvType`, `Dist`, and event-bus types never appear on a public method signature, return type, or field. Loader-specific glue lives in `:fabric:` / `:neoforge:` / `:forge:` source sets, behind the loader-neutral API surface.
2. **Binary-JAR consumption only.** Trove is never extracted into the consumer's source set. Allay reads the binary off the `troveBundle` configuration, scans bytecode, merges resources, and relocates via Shadow.
3. **MC 26.1+ only.** No obfuscation layer, no remap step, no intermediary publication — Trove targets versions that ship with official Mojang mappings.
4. **Configuration-cache compatible by construction.** Inherited from Allay; Trove's build contributes no configuration-time I/O.

## Consuming Trove

```properties
# gradle.properties (consumer)
library_id=me.roundaround:trove
```

```kotlin
// build.gradle.kts (consumer)
plugins {
  id("me.roundaround.allay") version "x.y.z"
}

allay {
  library {
    version.set("5.0.0")    // pins trove-bom on troveBundle as a `platform`
    perLoader.set(true)     // resolves trove-{module} → trove-{loader}-{module}
  }
}

dependencies {
  troveBundle("me.roundaround:trove-config-gui")
  troveBundle("me.roundaround:trove-network")
  // Transitive closure (config → core/observables, config-gui → config/gui/observables)
  // flows from each module's published POM — no manual graph declaration needed.
}
```

Allay then, at the consumer's build:

- Pulls Trove's binary JARs off `troveBundle`, scans them with ASM, and folds Trove's `@Mixin` / `@MixinEnv` / `@InjectedInterface` declarations into the consumer's manifest.
- Merges `assets/trove/lang/*.json` into the consumer's lang, expanding `${modId}` against the consumer's mod ID.
- Rewrites Trove's mixin configs (file names + `package` field) into the consumer's namespace.
- Relocates `me.roundaround.trove.*` → `{groupId}.{modId}.trove.*` and `assets/trove/` → `assets/{modId}/` at Shadow time.
- Generates a `me.roundaround.trove.gen.BundleInfo` class carrying the consumer's identity into Trove's namespace, so Trove's compiled bytecode can read the host mod's `MOD_ID` / `GROUP_ID` / etc. at runtime (after relocation the FQN resolves to `{groupId}.{modId}.trove.gen.BundleInfo`).

End result: two consumer mods bundling different Trove versions never collide in a shared JVM, and the mod loader sees only the consumer's manifest — Trove is invisible.

Full consumption contract in [`SPEC.md`](SPEC.md) §6; the integration showcase at [`../examplemod/`](../examplemod/) exercises every Trove module on all three loaders.

> **Future plumbing rename:** Allay's `troveBundle` configuration becomes a generic `libBundle` (workspace `TASKS.md` AL-002). Migration is mechanical — change the configuration name in the consumer's `dependencies { … }` block. Trove's published coordinates are unchanged.

## Per-loader notes

- **Fabric** — the historical home loader (RoundaLib was Fabric-only). Every module's Fabric-side glue is the reference shape: class tweakers, screen-input mixins, `fabric.mod.json` entrypoints under `modules/{module}/fabric/`.
- **NeoForge** — every module ships its NeoForge axis. Loader-side glue uses `IEventBus` lifecycle hooks and the `@Mod` entrypoint. Mixin runtime is the same SpongePowered Mixin as Fabric, so common-source-set accessor mixins (e.g. `GuiGraphicsExtractorAccessor` in `gui`) work on NeoForge unchanged.
- **Forge** — Forge 26.1+'s event bus has converged toward NeoForge's, so the Forge-side glue is structurally a near-mirror of the NeoForge subprojects (same `@Mod` constructor shape, same `IEventBus` hooks). Co-equal with Fabric + NeoForge as a v1 target.

The `observables` and `network` modules are pure Java + pure Mojang and compile to bytecode-identical content across all three loaders — they exist per-loader only to satisfy Trove's single-loader-per-build invariant ([`SPEC.md`](SPEC.md) §3.5).

## Layout

```
trove/
  settings.gradle.kts   # declares 18 (module, loader) subprojects flat: :trove-{loader}-{module}
  build.gradle.kts      # POM-only `trove-bom` aggregating every (module, loader) coord
  gradle.properties     # shared identity: group_id, mod_version, minecraft_version
  modules/
    {core, observables, config, config-gui, gui, network}/
      common/           # NOT a subproject; src-merged into each loader subproject via srcDir
      fabric/           # one of the 18 subprojects, mod_id=trove-fabric-{module}, applies Allay
      neoforge/         # mod_id=trove-neoforge-{module}
      forge/            # mod_id=trove-forge-{module}
```

The flat project-path convention (`:trove-fabric-config` rather than `:modules:config:fabric`) is intentional — it keeps Gradle's variant-aware module identifier unique across the eighteen siblings. See [`settings.gradle.kts`](settings.gradle.kts) for the rationale.

## Build

```sh
./gradlew :trove-fabric-config:build       # one (module, loader) pair
./gradlew build                            # all 18 + BOM
```

Java 25 toolchain, Gradle 9.x, configuration-cache enabled. Trove is built *by Allay*, so the plugin must be on the build classpath. This repo points at Maven Local by default (`allay_plugin_maven_local=true` in `gradle.properties`); flip to `false` to pull from the released Roundaround Maven repo.

There is no `publishMod` workflow at the Trove level — Trove is a library, not a hosted mod, so Modrinth / CurseForge publishing is intentionally skipped.

## See also

- [`SPEC.md`](SPEC.md) — full design contract (modules, public APIs, consumption model, build & publication, predecessor migration).
- [`MIGRATION.md`](MIGRATION.md) — step-by-step guide for consumer mods upgrading from legacy RoundaLib to Trove (Gradle plugin swap, library_id property, package rename, replaced events).
- [`CLAUDE.md`](CLAUDE.md) — repo-local agent guidance.
- [`../claude-workdir/TASKS.md`](../claude-workdir/TASKS.md) — workspace task list; Trove items under `TR-NNN`.
- [`../allay/README.md`](../allay/README.md) — the Gradle plugin that builds Trove and bundles it into consumer mods.
- [`../examplemod/`](../examplemod/) — multi-loader integration example exercising every Trove module across all three loaders.
- [`../roundalib/`](../roundalib/) — Trove's legacy predecessor (Fabric-only, read-only reference).
