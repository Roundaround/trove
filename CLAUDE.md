# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Repository state

This repo is **pre-implementation**. The only tracked content is the `gradle init` skeleton plus `SPEC.md`. There is no Java source, no module subprojects on disk, and no working build beyond `./gradlew help`. When you see compiled class files under `buildSrc/build/` or empty `modules/config/fabric/.gradle/` directories, those are stale local artifacts — not a partial implementation.

`SPEC.md` is the design contract. **Read it before doing any architectural or build work** — it is detailed enough that a re-implementation can be derived from it end-to-end, and it overrides any habits carried over from RoundaLib (the predecessor library being replaced; sibling checkout at `../roundalib/`).

## What Trove is

Trove is a shared Minecraft mod library targeting **Minecraft 26.1+ on both Fabric and NeoForge**. 26.1 is the floor because it is the first version whose runtime classes ship deobfuscated — **Trove supports no obfuscated Minecraft versions**, and the absence of mappings/intermediary/remap/access-widener tooling is a deliberate consequence (SPEC §1.2). It is the successor to RoundaLib and is intentionally re-architected to:

- Have a **loader-agnostic public API** at `me.roundaround.trove.*` — no `net.fabricmc.*`, `net.neoforged.*`, `EnvType`, `Dist`, or event-bus types may appear on a public method signature.
- Be **built by Allay** (sibling project at `../allay/`, see `../allay/SPEC.md`) running in `configureForLibrary()` mode. Trove introduces no toolchain plugin of its own and **does not use fabric-loom or NeoGradle/ModDevGradle directly** — Allay provides the toolchain.
- Be **consumed only as binary JARs** via Allay's `library { … }` DSL. Trove never ships a source-shaded artifact, never publishes a "common" runtime artifact, and is invisible to the mod loader at runtime (the consumer's Allay build relocates Trove's package into a per-consumer namespace via Shadow).

## Architecture (high level)

Repository layout is a Gradle composite build of `(module, loader)` pairs:

```
modules/{module}/
  common/          # loader-agnostic Java + resources (NOT a Gradle project)
  fabric/          # Allay-applied subproject; src-merges ../common/
  neoforge/        # Allay-applied subproject; src-merges ../common/
```

`common/` is **never a published project** — its sources are wired into each loader subproject via `sourceSets.main.java.srcDir(…)` and compiled twice (once per loader) into independent JARs. This avoids ever shipping a separate "common" artifact that consumers would have to reason about.

The six modules and their dependency graph (SPEC §3.4):

```
observables  → (none)
core         → (none)
network      → (none)
gui          → (none; Mojang client only)
config       → core, observables
config-gui   → config, gui, observables
```

Published coordinates are `me.roundaround:trove-{loader}-{module}:{mod_version}+{minecraft_version}`, twelve JARs per release.

## Two architectural invariants that override everything else

These are SPEC §2. A change that violates either is a regression even if it compiles and tests pass:

1. **No loader types in the public API.** Public surface may reference only `net.minecraft.*` / `com.mojang.*`, JDK, `org.jetbrains.annotations.*`, Trove's own types, and Allay's annotation API (`@Entrypoint`, `@MixinEnv`, `@InjectedInterface`). Loader-specific glue lives under `me.roundaround.trove.fabric.*` / `me.roundaround.trove.neoforge.*` and is invoked only by Trove's own loader-side bootstrap, never by consumers.

2. **No source extraction at consume time.** Trove is consumed as a binary JAR. The only thing that crosses into the consumer's source set is Allay's auto-generated `me.roundaround.trove.gen.BundleInfo` contract class (Allay SPEC §5.4 step 2). Trove ships its own stub of `BundleInfo` for standalone compilation; Shadow excludes the stub from bundled output.

When in doubt about whether a type, event, or annotation belongs on a public API: if it forces a consumer to `import net.fabricmc…` or `import net.neoforged…`, it does not.

## Cross-cutting design rules from SPEC.md

- Every `(module, loader)` subproject applies `id("me.roundaround.allay")` and calls `allay { configureForLibrary() }`. Library mode disables `populateModResources`, `Constants` generation, and the relocating Shadow JAR — Trove ships a normal JAR and authors its own `fabric.mod.json` / `neoforge.mods.toml` and mixin configs by hand under `src/main/resources/`. See SPEC §4.
- The hand-authored loader manifests exist only so modules can be loaded standalone for development. In a consumer's bundled build, Allay strips the library FMJ and folds Trove's mixins into the consumer's own manifest — Trove is **not** a separately-loaded mod in the consumer's runtime.
- `me.roundaround.trove.PathAccessor`, `Env`, `ClientLifecycle`, and `ScreenInput` are loader-neutral abstractions whose implementations are bootstrapped by per-loader code at mod init. Consumers only see the neutral surface; they never call `PathAccessor.bootstrap(…)`.
- Two modules (`observables`, `network`) have no loader-specific glue at all — both loader artifacts compile bytecode-identical content and exist only to satisfy the single-loader-per-consumer invariant (SPEC §3.5).
- A consumer mod targets exactly one loader per Gradle build. Mixing `trove-fabric-*` and `trove-neoforge-*` in the same build is unsupported and should fail loudly.
- All twelve JARs share a single `mod_version`. Per-module independent versioning is out of scope.

## Build and dev commands

The Gradle wrapper is `./gradlew` (Gradle 9.2.0). Once the module subprojects exist:

```sh
./gradlew :modules:core:fabric:build
./gradlew :modules:core:neoforge:build
./gradlew build                  # builds all (module, loader) pairs
```

There is **no `publishMod` workflow** — Trove is a library, not a hosted mod, so Modrinth/CurseForge publishing is intentionally skipped. Maven publishing follows Allay SPEC §5.8: when `selfHostedMavenUser` / `selfHostedMavenPass` are set, each subproject's `publishMavenPublicationToRoundaroundMavenRepositoryRepository` task is configured, plus a `publishAll` aggregator at the repo root.

Until subprojects exist, only root-level Gradle tasks (`./gradlew help`, `./gradlew projects`) will work.

## Hard dependency on Allay parameterization

Allay currently hardcodes the library identity around `me.roundaround:roundalib` (artifact pattern, relocation source, `BundleInfo` package, `roundalibBundle` configuration name, `assets/roundalib/` rewrite source, `LibModule` enum). **Trove cannot be bundled by Allay until that identity is parameterized** — SPEC §6.1 lists the exact substitutions needed. The intended phasing (SPEC §10) is to land Allay's parameterization *first*, then stand up the Trove repo skeleton, then port modules in order: `observables` → `core` → `network` → `gui` → `config` → `config-gui`.

When working on Trove, treat the Allay parameterization as a precondition: if you find yourself needing a behavior from Allay that hasn't been parameterized yet, the fix likely belongs in `../allay/`, not in a Trove workaround.

## Naming carried over from RoundaLib

- Group: `me.roundaround` (unchanged from RoundaLib).
- Package root: `me.roundaround.trove.*` (replaces `me.roundaround.roundalib.*`).
- Asset namespace: `assets/trove/…` (rewritten to `assets/{modId}/…` by Allay at consumer build time).
- Mixin configs: `trove-{loader}-{module}.mixins.json` (renamed by Allay to `{modId}.{name}.mixins.json` at consumer build time).
- The legacy `roundalib-gradle` plugin is fully retired — its responsibilities split between Allay (build, publish, annotation scanning, library bundling) and per-subproject `build.gradle.kts` (source-merge, dependency declarations).

SPEC §8 has the full RoundaLib → Trove migration table; consult it before reintroducing any RoundaLib-era pattern.
