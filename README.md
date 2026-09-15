# Trove

A shared library for Minecraft mods on **Minecraft 26.1+**, consumed as a binary JAR and folded into the consumer mod's namespace by [Allay](../allay/README.md)'s library-bundling pipeline. Trove is the successor to [RoundaLib](../roundalib/) — re-architected from scratch around official Mojang mappings, loader-agnostic public APIs, and binary-only consumption.

> **Status:** v1.6.0+26.3 on `main` (**Fabric only** until NeoForge / Forge ship 26.3 builds; the `26.2` and `26.1` branches carry v1.6.0+26.2 / v1.6.0+26.1 on all three loaders — equal minors carry equal feature sets), pre-first-public-release. Trove ships on **Fabric, NeoForge, and Forge** — `core` and `gametest` per-loader, the rest loader-neutral — plus a BOM. 1.6.0 adds read-only config screens and detached in-memory config stores.

## Modules

| Module | Purpose | Inter-module deps |
|---|---|---|
| `core` | Cross-cutting utilities + adapters: `PathAccessor`, `LoggerOutputStream`, `Env` (replaces `EnvType`/`Dist`), `ClientLifecycle`, `ScreenInput` | — |
| `observables` | Reactive `Observable<T>` / `Subject<T>` / `Computed<T>` primitives | — |
| `config` | Typed `ConfigOption<T>` model, file-backed stores (game- + world-scoped), JSON/JSONC/Properties/YAML/TOML serializers, pending/saved listeners, `Panic` handling | `core`, `observables` |
| `gui` | Layout primitives (`LinearLayoutWidget`, `ThreeSectionLayoutWidget`, `GridWidget`, …), widgets (incl. `ColorPickerWidget`), icon sprites, `BaseScreen` scaffolding | — |
| `config-gui` | Editor screens + controls (`ConfigScreen`, `IntSliderControl`, `EnumCycleControl`, `ColorControl`, …) for `ModConfig` instances | `config`, `gui`, `observables` |
| `gametest` | Per-loader self-starting test mod driving `@ClientGameTest` / `@ServerGameTest` runs: `ClientTestContext` (screen/world driving, golden-screenshot assertions via `assertScreenshot`), `TestWorldBuilder`, JUnit-XML reporting | `common` (compileOnly) |
| `network` | Packet codec utilities (`TrovePacketCodecs`), request/response correlation (`RequestTracker`) | — |
| `datagen` | Loader-neutral, Fabric-style data-generation helpers — model / tag / recipe / language / loot provider bases plus the `AllayDataGenerator` / `Pack` entry contract; driven by Allay's `runData` task (see [Data generation](#data-generation)) | — |

`core` publishes once per loader (`me.roundaround:trove-{fabric,neoforge,forge}-core`); every other module is loader-neutral and publishes a single JAR (`me.roundaround:trove-{module}`). A POM-only `me.roundaround:trove-bom` pins the matching versions.

## Architectural commitments

These rules override everything else:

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
    version.set("1.2.0")    // pins trove-bom on troveBundle as a `platform`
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

The integration showcase at [`../examplemod/`](../examplemod/) exercises every Trove module on all three loaders.

> **Future plumbing rename:** Allay's `troveBundle` configuration becomes a generic `libBundle`. Migration is mechanical — change the configuration name in the consumer's `dependencies { … }` block. Trove's published coordinates are unchanged.

## Data generation

`trove-datagen` is a loader-neutral, Fabric-style data-generation helper API. It runs under Allay's `runData` task — a vanilla `net.minecraft.data` launcher with **no loader on the classpath** — and is discovered through Allay's `@DataGen` annotation. Generated assets land in the consumer's committed `src/main/generated` and are folded into the mod resources, so they ship in the JAR for all three loaders without re-running datagen. See [Allay's README — Data generation](../allay/README.md#data-generation) for the build-side wiring (`runData`, the `datagen { }` DSL, `@DataGen` discovery); this section covers the provider API.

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

An item-model provider loops over content (the kind of generation a mod like `axolotl-buckets` does by hand today):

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

- **Fabric** — the historical home loader (RoundaLib was Fabric-only). Every module's Fabric-side glue is the reference shape: class tweakers, screen-input mixins, `fabric.mod.json` entrypoints under `modules/{module}/fabric/`.
- **NeoForge** — every module ships its NeoForge axis. Loader-side glue uses `IEventBus` lifecycle hooks and the `@Mod` entrypoint. Mixin runtime is the same SpongePowered Mixin as Fabric, so common-source-set accessor mixins (e.g. `GuiGraphicsExtractorAccessor` in `gui`) work on NeoForge unchanged.
- **Forge** — Forge 26.1+'s event bus has converged toward NeoForge's, so the Forge-side glue is structurally a near-mirror of the NeoForge subprojects (same `@Mod` constructor shape, same `IEventBus` hooks). Co-equal with Fabric + NeoForge as a v1 target. (It was briefly deferred on the 26.2 line until an upstream Forge 26.2 build shipped; restored in 1.4.0+26.2.)

The `observables` and `network` modules are pure Java + pure Mojang and compile to bytecode-identical content across all three loaders — they exist per-loader only to satisfy Trove's single-loader-per-build invariant.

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

- [`MIGRATION.md`](MIGRATION.md) — step-by-step guide for consumer mods upgrading from legacy RoundaLib to Trove (Gradle plugin swap, library_id property, package rename, replaced events).
- [`CLAUDE.md`](CLAUDE.md) — repo-local agent guidance.
- [`../allay/README.md`](../allay/README.md) — the Gradle plugin that builds Trove and bundles it into consumer mods.
- [`../examplemod/`](../examplemod/) — multi-loader integration example exercising every Trove module across all three loaders.
- [`../roundalib/`](../roundalib/) — Trove's legacy predecessor (Fabric-only, read-only reference).
