# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Repository state

This repo is **mid-implementation**. The skeleton and all six module ports (`observables`, `core`, `network`, `gui`, `config`, `config-gui`) are landed on the **Fabric + NeoForge axis**, plus cross-cutting wiring and end-to-end consumer validation. The **Forge axis** is queued as the next implementation batch. (Earlier revisions of this file described the repo as "pre-implementation"; that wording is stale.)

The architecture below overrides any habits carried over from RoundaLib (the predecessor library being replaced; sibling checkout at `../roundalib/`).

## What Trove is

Trove is a shared Minecraft mod library targeting **Minecraft 26.1+ on Fabric, NeoForge, and Forge — all three loaders are first-class v1 targets**. 26.1 is the floor because it is the first version whose runtime classes ship deobfuscated — **Trove supports no obfuscated Minecraft versions**, and the absence of mappings/intermediary/remap/access-widener tooling is a deliberate consequence.

> **26.2 line: Forge is temporarily deferred.** The current release is `1.2.0+26.2`, built on **Fabric + NeoForge only** — no upstream Forge 26.2 build exists yet (latest Forge is `26.1.2-64.0.9`), so its game artifact can't be resolved. The `forge` subprojects are still in-tree but unregistered: `"forge"` was dropped from `loaders` in `settings.gradle.kts` and from `troveLoaders` in `build.gradle.kts`. To restore Forge once it ships 26.2, re-add `"forge"` to both lists and bump `modules/{core,gametest}/forge/gradle.properties` `loader_version`. Forge remains a co-equal target on the 26.1 line. All three loaders are still the design intent. It is the successor to RoundaLib and is intentionally re-architected to:

- Have a **loader-agnostic public API** at `me.roundaround.trove.*` — no `net.fabricmc.*`, `net.neoforged.*`, `net.minecraftforge.*`, `EnvType`, `Dist`, or event-bus types may appear on a public method signature.
- Be **built by Allay** (sibling project at `../allay/`) running in `configureForLibrary()` mode. Trove introduces no toolchain plugin of its own and **does not use fabric-loom or NeoGradle/ModDevGradle/ForgeGradle directly** — Allay provides the toolchain.
- Be **consumed only as binary JARs** via Allay's `library { … }` DSL. Trove never ships a source-shaded artifact, never publishes a "common" runtime artifact, and is invisible to the mod loader at runtime (the consumer's Allay build relocates Trove's package into a per-consumer namespace via Shadow).

## Architecture (high level)

Repository layout is a Gradle composite build of `(module, loader)` pairs:

```
modules/{module}/
  common/          # loader-agnostic Java + resources (NOT a Gradle project)
  fabric/          # Allay-applied subproject; src-merges ../common/
  neoforge/        # Allay-applied subproject; src-merges ../common/
  forge/           # Allay-applied subproject; src-merges ../common/
```

`common/` is **never a published project** — its sources are wired into each loader subproject via `sourceSets.main.java.srcDir(…)` and compiled three times (once per loader) into independent JARs. This avoids ever shipping a separate "common" artifact that consumers would have to reason about.

The six modules and their dependency graph:

```
observables  → (none)
core         → (none)
network      → (none)
gui          → (none; Mojang client only)
config       → core, observables
config-gui   → config, gui, observables
```

Published coordinates are `me.roundaround:trove-{loader}-{module}:{mod_version}+{minecraft_version}`, **eighteen** JARs per release (6 modules × 3 loaders) plus the `me.roundaround:trove-bom` POM-only artifact. Current implementation state: 12 of the 18 JARs ship (Fabric + NeoForge); the 6 Forge-axis JARs are next.

## Two architectural invariants that override everything else

A change that violates either is a regression even if it compiles and tests pass:

1. **No loader types in the public API.** Public surface may reference only `net.minecraft.*` / `com.mojang.*`, JDK, `org.jetbrains.annotations.*`, Trove's own types, and Allay's annotation API (`@Entrypoint`, `@MixinEnv`, `@InjectedInterface`). Loader-specific glue lives under `me.roundaround.trove.fabric.*` / `me.roundaround.trove.neoforge.*` / `me.roundaround.trove.forge.*` and is invoked only by Trove's own loader-side bootstrap, never by consumers.

2. **No source extraction at consume time.** Trove is consumed as a binary JAR. The only thing that crosses into the consumer's source set is Allay's auto-generated `me.roundaround.trove.gen.BundleInfo` contract class. Trove ships its own stub of `BundleInfo` for standalone compilation; Shadow excludes the stub from bundled output.

When in doubt about whether a type, event, or annotation belongs on a public API: if it forces a consumer to `import net.fabricmc…`, `import net.neoforged…`, or `import net.minecraftforge…`, it does not.

## Cross-cutting design rules

- Every `(module, loader)` subproject applies `id("me.roundaround.allay")` and calls `allay { configureForLibrary() }`. Library mode disables `populateModResources`, `Constants` generation, and the relocating Shadow JAR — Trove ships a normal JAR and authors its own `fabric.mod.json` / `META-INF/neoforge.mods.toml` / `META-INF/mods.toml` (Forge) and mixin configs by hand under `src/main/resources/`.
- The hand-authored loader manifests exist only so modules can be loaded standalone for development. In a consumer's bundled build, Allay strips the library FMJ and folds Trove's mixins into the consumer's own manifest — Trove is **not** a separately-loaded mod in the consumer's runtime.
- `me.roundaround.trove.PathAccessor`, `Env`, `ClientLifecycle`, and `ScreenInput` are loader-neutral abstractions whose implementations are bootstrapped by per-loader code at mod init. Consumers only see the neutral surface; they never call `PathAccessor.bootstrap(…)`.
- Two modules (`observables`, `network`) have no loader-specific glue at all — all three loader artifacts compile bytecode-identical content and exist only to satisfy the single-loader-per-consumer invariant.
- A consumer mod targets exactly one loader per Gradle build. Mixing `trove-fabric-*`, `trove-neoforge-*`, and `trove-forge-*` in the same build is unsupported and should fail loudly.
- All eighteen JARs share a single `mod_version`. Per-module independent versioning is out of scope.

## Build and dev commands

The Gradle wrapper is `./gradlew` (Gradle 9.2.0). Project paths are flat (`:trove-{loader}-{module}`) to avoid Gradle's default-capability collision between sibling subprojects sharing a leaf directory name:

```sh
./gradlew :trove-fabric-core:build
./gradlew :trove-neoforge-core:build
./gradlew :trove-forge-core:build        # once the Forge axis lands
./gradlew build                          # builds all (module, loader) pairs
```

There is **no `publishMod` workflow** — Trove is a library, not a hosted mod, so Modrinth/CurseForge publishing is intentionally skipped. Maven publishing: when `selfHostedMavenUser` / `selfHostedMavenPass` are set, each subproject's `publishMavenPublicationToRoundaroundMavenRepository` task is configured, plus a root-level `publishAll` aggregator that also covers the `trove-bom` POM-only artifact.

## Hard dependency on Allay parameterization

Allay's library-identity parameterization has fully landed — `library_id` property, eager `{libId}Bundle` configuration creation, BOM platform dep, per-loader dependency-substitution rule, library-mode `compileOnly` + test-scope routing for loader/game/mixin deps. Trove now bundles cleanly under the new DSL surface; the open scope work is the Forge axis port.

When working on Trove, treat the Allay parameterization as a precondition: if you find yourself needing a behavior from Allay that hasn't been parameterized yet, the fix likely belongs in `../allay/`, not in a Trove workaround.

## Naming carried over from RoundaLib

- Group: `me.roundaround` (unchanged from RoundaLib).
- Package root: `me.roundaround.trove.*` (replaces `me.roundaround.roundalib.*`).
- Loader-glue subpackages: `me.roundaround.trove.fabric.*` / `me.roundaround.trove.neoforge.*` / `me.roundaround.trove.forge.*` for the per-loader bootstrap, mixin classes, event-bus adapters, etc.
- Asset namespace: `assets/trove/…` (rewritten to `assets/{modId}/…` by Allay at consumer build time).
- Mixin configs: `trove-{loader}-{module}.mixins.json` (renamed by Allay to `{modId}.{name}.mixins.json` at consumer build time).
- The legacy `roundalib-gradle` plugin is fully retired — its responsibilities split between Allay (build, publish, annotation scanning, library bundling) and per-subproject `build.gradle.kts` (source-merge, dependency declarations).

`MIGRATION.md` has the full RoundaLib → Trove migration table; consult it before reintroducing any RoundaLib-era pattern.
