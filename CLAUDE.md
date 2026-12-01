# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Repository state

This repo implements the Trove shared library across several modules (loader-neutral abstractions plus per-loader bootstrap). Which modules, loaders and Minecraft versions are currently shipped — and whether a loader is temporarily behind on the newest Minecraft line while its upstream toolchain catches up — changes over time; [`README.md`](README.md) is the source of truth.

The architecture below overrides any habits carried over from [RoundaLib](https://github.com/Roundaround/mc-fabric-roundalib), the Fabric-only predecessor library Trove replaces.

## What Trove is

Trove is a shared Minecraft mod library targeting **Minecraft 26.1+ on Fabric, NeoForge, and Forge — all three loaders are first-class targets**. 26.1 is the floor because it is the first version whose runtime classes ship deobfuscated — **Trove supports no obfuscated Minecraft versions**, and the absence of mappings/intermediary/remap/access-widener tooling is a deliberate consequence. It is the successor to RoundaLib and is intentionally re-architected to:

- Have a **loader-agnostic public API** at `me.roundaround.trove.*` — no `net.fabricmc.*`, `net.neoforged.*`, `net.minecraftforge.*`, `EnvType`, `Dist`, or event-bus types may appear on a public method signature.
- Be **built by [Allay](https://github.com/Roundaround/allay)** in library mode. Trove introduces no toolchain plugin of its own and **does not use fabric-loom or NeoGradle/ModDevGradle/ForgeGradle directly** — Allay provides the toolchain.
- Be **consumed only as binary JARs** through a consumer's `libBundle` dependencies. Trove never ships a source-shaded artifact and is invisible to the mod loader at runtime (the consumer's Allay build relocates Trove's package into a per-consumer namespace via Shadow).

## Architecture (high level)

Two kinds of module, laid out flat as Gradle subprojects:

```
modules/{core, gametest}/      # per-loader: one subproject per loader
  common/                      # gametest only: loader-agnostic source (NOT a Gradle project)
  fabric/  neoforge/  forge/   # :trove-{loader}-{module}, applies Allay with libraryMode()
modules/{common, observables, network, config, gui, config-gui, datagen}/
                               # loader-neutral: one subproject each, :trove-{module},
                               # loader_neutral=true + loaderNeutralLibraryMode()
```

Only `core` (the per-loader runtime behind `common`'s API) and `gametest` (the test-only harness mod) carry loader-specific code. Every other module is pure Java + Mojang and publishes one JAR all three loaders share. The README's Modules table lists each module's purpose and inter-module dependencies.

Published coordinates are `me.roundaround:trove-{loader}-{core,gametest}` and `me.roundaround:trove-{module}`, all at `{mod_version}+{minecraft_version}`, plus the POM-only `me.roundaround:trove-bom` that pins them.

## Two architectural invariants that override everything else

A change that violates either is a regression even if it compiles and tests pass:

1. **No loader types in the public API.** Public surface may reference only `net.minecraft.*` / `com.mojang.*`, JDK, `org.jetbrains.annotations.*`, Trove's own types, and Allay's annotation API (`@Entrypoint`, `@MixinEnv`, `@InjectedInterface`). Loader-specific glue lives under `me.roundaround.trove.fabric.*` / `me.roundaround.trove.neoforge.*` / `me.roundaround.trove.forge.*` and is invoked only by Trove's own loader-side bootstrap, never by consumers.

2. **No source extraction at consume time.** Trove is consumed as a binary JAR. The only thing that crosses into the consumer's source set is Allay's auto-generated `me.roundaround.trove.gen.BundleInfo` contract class. Trove ships its own stub of `BundleInfo` for standalone compilation; Shadow excludes the stub from bundled output.

When in doubt about whether a type, event, or annotation belongs on a public API: if it forces a consumer to `import net.fabricmc…`, `import net.neoforged…`, or `import net.minecraftforge…`, it does not.

## Cross-cutting design rules

- Library mode disables `populateModResources`, `Constants` generation, and the relocating Shadow JAR — Trove ships a normal JAR and authors its own loader manifests (`fabric.mod.json` / `META-INF/neoforge.mods.toml` / `META-INF/mods.toml`) and mixin configs by hand under `src/main/resources/`.
- The hand-authored loader manifests exist only so modules can be loaded standalone for development. In a consumer's bundled build, Allay strips the library FMJ and folds Trove's mixins into the consumer's own manifest — Trove is **not** a separately-loaded mod in the consumer's runtime.
- `PathAccessor`, `Env`, `ClientLifecycle`, and `ScreenInput` (in `common`) are loader-neutral abstractions whose implementations `core` bootstraps at mod init. Consumers only see the neutral surface; they never call `PathAccessor.bootstrap(…)`.
- A consumer mod targets exactly one loader per Gradle build. Mixing `trove-fabric-*`, `trove-neoforge-*`, and `trove-forge-*` in the same build is unsupported and should fail loudly.
- Every published JAR shares a single `mod_version`. Per-module independent versioning is out of scope.

## Build and dev commands

The Gradle wrapper is `./gradlew` (Gradle 9.2.0). Project paths are flat (`:trove-{loader}-{module}`, `:trove-{module}`) to avoid Gradle's default-capability collision between sibling subprojects sharing a leaf directory name:

```sh
./gradlew :trove-fabric-core:build
./gradlew :trove-config:build
./gradlew build                          # every subproject + the BOM
```

There is **no `publishMod` workflow** — Trove is a library, not a hosted mod, so Modrinth/CurseForge publishing is intentionally skipped. Maven publishing: `gradle.properties` sets `releaseMavenName=RoundaroundMaven` and `releaseMavenUrl`; once `releaseMavenUser` / `releaseMavenPass` are also set (CI secrets or `~/.gradle/gradle.properties`), Allay registers each subproject's `publishMavenPublicationToRoundaroundMavenRepository` task and the root-level `publishAll` aggregator covers them plus the `trove-bom` POM-only artifact. Without the URL the repository, and so the task, does not exist.

## Fix Allay gaps in Allay

If you find yourself needing a behavior from Allay that it doesn't offer yet, the fix belongs in Allay, not in a Trove workaround.

## Naming carried over from RoundaLib

- Group: `me.roundaround` (unchanged from RoundaLib).
- Package root: `me.roundaround.trove.*` (replaces `me.roundaround.roundalib.*`).
- Loader-glue subpackages: `me.roundaround.trove.fabric.*` / `me.roundaround.trove.neoforge.*` / `me.roundaround.trove.forge.*` for the per-loader bootstrap, mixin classes, event-bus adapters, etc.
- Asset namespace: `assets/trove/…` (rewritten to `assets/{modId}/…` by Allay at consumer build time).
- Mixin configs: `{mod_id}.mixins.json` — `trove-common.mixins.json`, `trove-fabric-core.mixins.json`, … (renamed by Allay to `{modId}.{name}.mixins.json` at consumer build time).
- The legacy `roundalib-gradle` plugin is fully retired — its responsibilities split between Allay (build, publish, annotation scanning, library bundling) and per-subproject `build.gradle.kts` (source-merge, dependency declarations).

`MIGRATION.md` has the full RoundaLib → Trove migration table; consult it before reintroducing any RoundaLib-era pattern.
