# Trove

A shared library for Minecraft mods on **Minecraft 26.1+**, consumed as a binary JAR and folded into the consumer mod's namespace by [Allay](https://github.com/Roundaround/allay)'s library-bundling pipeline. Trove is the successor to RoundaLib — re-architected from scratch around official Mojang mappings, loader-agnostic public APIs, and binary-only consumption.

## Supported versions

Trove targets Fabric, NeoForge and Forge as co-equal loaders, and carries one branch per Minecraft line. A loader appears on a line as soon as that loader ships a build for it — lines already released never wait for a loader that is still catching up.

| Minecraft | Branch | Version | Fabric | NeoForge | Forge |
|---|---|---|---|---|---|
| 26.4 | `main` | 1.9.3+26.4 | ✅ | ✅ *on NeoForge 26.4 beta* | ✅ |
| 26.3 | `26.3` | 1.8.5+26.3 | ✅ | ✅ *on NeoForge 26.3 beta* | ✅ |
| 26.2 | `26.2` | 1.8.5+26.2 | ✅ | ✅ | ✅ |
| 26.1 | `26.1` | 1.8.5+26.1 | ✅ | ✅ | ✅ |

Equal minors carry equal feature sets. A loader missing from a line is waiting on its own upstream toolchain, never on a Trove feature, and it joins the line at the same feature level as soon as upstream ships. On 26.3, NeoForge came in on its first beta and Forge followed in 1.7.2 when Forge 66 shipped. 26.4 had all three loaders from day one.

What each release changed is in [`changelogs/`](changelogs/), one file per version. Moving a mod to a newer Minecraft line is covered in [`updating/`](updating/).

## Modules

| Module | Purpose | Inter-module deps |
|---|---|---|
| `common` | The loader-neutral API every other module builds on: `Env` (replaces `EnvType`/`Dist`), `PathAccessor`, lifecycle and screen events (`ClientLifecycle`, `ServerLifecycle`, `ScreenInput`, …), key bindings, networking registration, built-in resource packs, `LoggerOutputStream`, `Color` | — |
| `core` | The per-loader runtime behind `common`: the loader entrypoint, the `PathAccessor` implementation, and the event, networking, key-binding and resource-pack bridges | `common` |
| `observables` | Reactive `Observable<T>` / `Subject<T>` / `Computed<T>` primitives | — |
| `config` | Typed `ConfigOption<T>` model, file-backed stores (game- + world-scoped), JSON/JSONC/Properties/YAML/TOML serializers, pending/saved listeners, `Panic` handling | `common`, `observables` |
| `gui` | Layout primitives (`LinearLayoutWidget`, `ThreeSectionLayoutWidget`, `GridWidget`, …), widgets (incl. `ColorPickerWidget`), icon sprites, `BaseScreen` scaffolding | `common` |
| `config-gui` | Editor screens + controls (`ConfigScreen`, `IntSliderControl`, `EnumCycleControl`, `ColorControl`, …) for `ModConfig` instances | `common`, `config`, `gui`, `observables` |
| `network` | Packet codec utilities (`TrovePacketCodecs`), request/response correlation (`RequestTracker`) | — |
| `datagen` | Loader-neutral, Fabric-style data-generation helpers — model / tag / recipe / language / loot provider bases plus the `AllayDataGenerator` / `Pack` entry contract; driven by Allay's `runData` task (see [Data generation](#data-generation)) | — |
| `gametest` | Per-loader self-starting test mod driving `@ClientGameTest` / `@ServerGameTest` runs: `ClientTestContext` (screen/world driving, golden-screenshot assertions via `assertScreenshot`), `TestWorldBuilder`, JUnit-XML reporting, and from 1.8.0 an MCP bridge an AI agent can drive a dev client through (armed by Allay's `-Pallay.mcp`). From 1.9.3, client test runs ignore real input and leave the cursor alone (`-Dtrove.gametest.handsOff=false` to opt out). Goes on `gametestImplementation`, not `libBundle` | `common`, `config`, `config-gui` (compile-only) |

`core` and `gametest` publish once per loader (`me.roundaround:trove-{fabric,neoforge,forge}-{core,gametest}`); every other module is loader-neutral and publishes a single JAR (`me.roundaround:trove-{module}`). A POM-only `me.roundaround:trove-bom` pins the matching versions.

## Architectural commitments

These rules override everything else:

1. **No loader types in the public API.** `net.fabricmc.*`, `net.neoforged.*`, `net.minecraftforge.*`, `EnvType`, `Dist`, and event-bus types never appear on a public method signature, return type, or field. Loader-specific glue lives in `:fabric:` / `:neoforge:` / `:forge:` source sets, behind the loader-neutral API surface.
2. **Binary-JAR consumption only.** Trove is never extracted into the consumer's source set. Allay reads the binary off the `libBundle` configuration, scans bytecode, merges resources, and relocates via Shadow.
3. **MC 26.1+ only.** No obfuscation layer, no remap step, no intermediary publication — Trove targets versions that ship with official Mojang mappings.
4. **Configuration-cache compatible by construction.** Inherited from Allay; Trove's build contributes no configuration-time I/O.
5. **Loaders are added as upstream ships them, never in lockstep.** A Minecraft line goes out with whichever loaders have a build for it. Holding a release until every loader is ready would make the slowest loader set the pace for all of them, so the loader axis is deliberately allowed to be ragged at the newest line and converges as upstream catches up. See [Supported versions](#supported-versions).

## Consuming Trove

Trove is an ordinary Gradle dependency on the `libBundle` configuration Allay always creates. There is no `library { }` DSL block and no `library_id` property — bundling activates as soon as a `libBundle` dependency exists, and Allay derives the library's identity from the resolved artifact metadata.

```kotlin
// build.gradle.kts (consumer)
plugins {
  id("me.roundaround.allay") version "x.y.z"
}

repositories {
  // exclusiveContent keeps this repo from serving anything else, and keeps
  // anything else from serving Trove.
  exclusiveContent {
    forRepository { maven { url = uri("https://maven.rnda.dev/releases/") } }
    filter { includeModuleByRegex("me\\.roundaround", "trove(-.+)?") }
  }
}

dependencies {
  // The BOM pins every module's version, so the module deps stay versionless.
  libBundle(platform("me.roundaround:trove-bom:<version>"))

  // core is per-loader — spell the loader segment. Everything else is
  // loader-neutral and spelled once.
  libBundle("me.roundaround:trove-fabric-core")
  libBundle("me.roundaround:trove-config-gui")
  libBundle("me.roundaround:trove-network")
  // Transitive closure (config → common/observables, config-gui → config/gui/observables)
  // flows from each module's published POM — no manual graph declaration needed.
}
```

`trove-{loader}-core` is the piece that makes the loader-neutral surface work at runtime: without it `PathAccessor.get()` and `Env.current()` throw `IllegalStateException`.

Allay then, at the consumer's build:

- Pulls Trove's binary JARs off `libBundle`, scans them with ASM, and folds Trove's `@Mixin` / `@MixinEnv` / `@InjectedInterface` declarations into the consumer's manifest.
- Merges `assets/trove/lang/*.json` into the consumer's lang, expanding `${modId}` against the consumer's mod ID.
- Rewrites Trove's mixin configs (file names + `package` field) into the consumer's namespace.
- Relocates `me.roundaround.trove.*` → `{groupId}.{modId}.trove.*` and `assets/trove/` → `assets/{modId}/` at Shadow time.
- Generates a `me.roundaround.trove.gen.BundleInfo` class carrying the consumer's identity into Trove's namespace, so Trove's compiled bytecode can read the host mod's `MOD_ID` / `GROUP_ID` / etc. at runtime (after relocation the FQN resolves to `{groupId}.{modId}.trove.gen.BundleInfo`).

End result: two consumer mods bundling different Trove versions never collide in a shared JVM, and the mod loader sees only the consumer's manifest — Trove is invisible.

The integration showcase at [`examplemod`](https://github.com/Roundaround/mc-examplemod) exercises every Trove module on all three loaders.

## Data generation

`trove-datagen` is a loader-neutral, Fabric-style data-generation helper API. It runs under Allay's `runData` task — a vanilla `net.minecraft.data` launcher with **no loader on the classpath** — and is discovered through Allay's `@DataGen` annotation. Generated assets land in the consumer's committed `src/main/generated` and are folded into the mod resources, so they ship in the JAR for all three loaders without re-running datagen. See [Allay's README — Data generation](https://github.com/Roundaround/allay#data-generation) for the build-side wiring (`runData`, the `datagen { }` DSL, `@DataGen` discovery); this section covers the provider API.

### Entry contract

Annotate a class with `@DataGen` (from Allay's `api` jar) and implement `AllayDataGenerator` — it must have a public no-arg constructor. Register providers on the `Pack`:

```java
import me.roundaround.allay.api.DataGen;
import me.roundaround.trove.datagen.AllayDataGenerator;
import me.roundaround.trove.datagen.Pack;

@DataGen
public final class MyData implements AllayDataGenerator {
  @Override
  public void onInitializeDataGenerator(Pack pack) {
    pack.addProvider(MyModels::new);     // Pack.Factory          — create(ModOutput)
    pack.addProvider(MyBlockTags::new);  // Pack.RegistryFactory  — create(ModOutput, registries)
    pack.addProvider(MyRecipes::new);
    pack.addProvider(MyLang::new);
    pack.addProvider(MyBlockLoot::new);
  }
}
```

`Pack.addProvider` has two overloads: `Factory<T>` (`create(ModOutput)`) for providers that only need the mod-aware output, and `RegistryFactory<T>` (`create(ModOutput, CompletableFuture<HolderLookup.Provider>)`) for providers that also need the registry lookup. `ModOutput` is a `PackOutput` carrying the mod id, so output is namespaced to your mod automatically — no loader-specific `ModContainer`.

### Helper providers

Each wraps a vanilla `net.minecraft.data` provider and exposes only the override(s) you care about. All reference `net.minecraft.*` only — no `net.fabricmc` / `net.neoforged` / `net.minecraftforge` types.

| Class (`me.roundaround.trove.datagen.provider.*`) | Extend & override | Generates |
|---|---|---|
| `AllayModelProvider` | `generateItemModels(ItemModelGenerators)`, `generateBlockStateModels(BlockModelGenerators)` | item + block models (`assets/<mod>/{models,items,blockstates}`). Mod-scoped — no vanilla whole-registry validation. |
| `AllayTagProvider.Blocks` / `.Items` (or `AllayTagProvider<T>`) | `addTags(HolderLookup.Provider)`, building with `tag(TagKey<T>)` | tags (`data/<mod>/tags/…`) |
| `AllayRecipeProvider` | `createRecipeProvider(...)` returning an `AllayRecipeProvider.Provider` whose `buildRecipes()` you implement | recipes |
| `AllayLanguageProvider` | `generateTranslations(HolderLookup.Provider, TranslationBuilder)` | `assets/<mod>/lang/<code>.json` |
| `AllayBlockLootProvider` | `generate()` (vanilla `dropSelf`, `add`, `createOreDrop`, …) | block loot tables |

A language provider is the simplest (it needs no registered content):

```java
import me.roundaround.trove.datagen.ModOutput;
import me.roundaround.trove.datagen.provider.AllayLanguageProvider;
import net.minecraft.core.HolderLookup;
import java.util.concurrent.CompletableFuture;

public final class MyLang extends AllayLanguageProvider {
  public MyLang(ModOutput output, CompletableFuture<HolderLookup.Provider> registries) {
    super(output, "en_us", registries);
  }

  @Override
  public void generateTranslations(HolderLookup.Provider registries, TranslationBuilder b) {
    b.add("itemGroup.mymod.main", "My Mod");
    b.add(MyItems.RUBY, "Ruby"); // Item/Block/EntityType overloads resolve getDescriptionId()
  }
}
```

An item-model provider loops over content:

```java
public final class MyModels extends AllayModelProvider {
  public MyModels(ModOutput output) { super(output); }

  @Override public void generateBlockStateModels(BlockModelGenerators gen) {}

  @Override public void generateItemModels(ItemModelGenerators gen) {
    gen.generateFlatItem(MyItems.RUBY, ModelTemplates.FLAT_ITEM);
  }
}
```

### Consuming

Bundle the library alongside Trove's other modules and run datagen:

```kotlin
dependencies {
  libBundle(platform("me.roundaround:trove-bom:<version>"))
  libBundle("me.roundaround:trove-datagen")
}
```

```sh
./gradlew runData   # writes into src/main/generated
```

## Per-loader notes

- **Fabric** — the historical home loader (RoundaLib was Fabric-only). Its glue under `modules/{core,gametest}/fabric/` is the reference shape: entrypoints, screen-input mixins, `fabric.mod.json`.
- **NeoForge** — loader-side glue uses `IEventBus` lifecycle hooks and the `@Mod` entrypoint. Mixin runtime is the same SpongePowered Mixin as Fabric, so the accessor mixins in the loader-neutral modules work on NeoForge unchanged.
- **Forge** — Forge 26.1+'s event bus has converged toward NeoForge's, so the Forge glue is a near-mirror of the NeoForge subprojects (same `@Mod` constructor shape, same `IEventBus` hooks).

Only `core` and `gametest` carry loader-specific code. Every other module is pure Java + Mojang and publishes one JAR that all three loaders share.

## Layout

```
trove/
  settings.gradle.kts   # declares every subproject flat: :trove-{loader}-{module} and :trove-{module}
  build.gradle.kts      # POM-only `trove-bom` pinning every published coordinate
  gradle.properties     # shared identity: group_id, mod_version, minecraft_version
  modules/
    {core, gametest}/   # per-loader modules
      common/           # gametest only: NOT a subproject; src-merged into each loader subproject
      fabric/           # subproject :trove-fabric-{module}, applies Allay
      neoforge/         # :trove-neoforge-{module}
      forge/            # :trove-forge-{module}
    {common, observables, network, config, gui, config-gui, datagen}/
                        # loader-neutral modules, one subproject each: :trove-{module}
```

The flat project-path convention (`:trove-fabric-core` rather than `:modules:core:fabric`) is intentional — it keeps Gradle's variant-aware module identifier unique across siblings. See [`settings.gradle.kts`](settings.gradle.kts) for the rationale.

## Build

```sh
./gradlew :trove-fabric-core:build         # one (module, loader) pair
./gradlew :trove-config:build              # one loader-neutral module
./gradlew build                            # everything + BOM
```

Java 25 toolchain, Gradle 9.x, configuration-cache enabled. Trove is built *by Allay*, resolved from the Roundaround Maven repo (`allay_plugin_maven_local=false` in `gradle.properties`); pass `-Pallay_plugin_maven_local=true` to build against an Allay you published to Maven Local.

There is no `publishMod` workflow at the Trove level — Trove is a library, not a hosted mod, so Modrinth / CurseForge publishing is intentionally skipped.

## See also

- [`MIGRATION.md`](MIGRATION.md) — step-by-step guide for consumer mods upgrading from legacy RoundaLib to Trove (Gradle plugin swap, `libBundle` dependencies, package rename, replaced events).
- [`CLAUDE.md`](CLAUDE.md) — repo-local agent guidance.
- [Allay's README](https://github.com/Roundaround/allay) — the Gradle plugin that builds Trove and bundles it into consumer mods.
- [`examplemod`](https://github.com/Roundaround/mc-examplemod) — multi-loader integration example exercising every Trove module across all three loaders.
- [RoundaLib](https://github.com/Roundaround/mc-fabric-roundalib) — Trove's legacy predecessor (Fabric-only).
