package me.roundaround.trove.datagen.provider;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;
import me.roundaround.trove.datagen.ModOutput;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.CachedOutput;
import net.minecraft.data.DataProvider;
import net.minecraft.data.PackOutput;
import net.minecraft.data.loot.BlockLootSubProvider;
import net.minecraft.data.loot.LootTableSubProvider;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;

/**
 * Loader-neutral block-loot datagen helper. The consumer subclasses this and
 * overrides {@link #generate()}, calling the inherited vanilla
 * {@link BlockLootSubProvider} helpers ({@code dropSelf}, {@code add},
 * {@code createOreDrop}, ...). This class IS a {@link BlockLootSubProvider} so
 * those helpers are in scope, and it ALSO implements {@link DataProvider}:
 * since 26.3 loot tables are a reloadable registry bootstrapped through a
 * {@link LootTableSubProvider.Context}, so this supplies a collecting context
 * and serializes what the consumer registered straight to
 * {@code data/<modId>/loot_table/}.
 *
 * <p>Mod-scoping: vanilla {@link BlockLootSubProvider#run()} iterates EVERY
 * block in the registry and throws unless every registered loot table belongs
 * to a vanilla block and every vanilla-block loot table was produced. That
 * whole-registry contract is wrong for a mod, so {@code run()} is overridden to
 * emit ONLY the tables the consumer registered (tracked locally as
 * {@code add(...)} is called), with no missing-table or leftover-table
 * validation against the full block registry.
 */
public abstract class AllayBlockLootProvider extends BlockLootSubProvider implements DataProvider {
  private final ModOutput modOutput;
  private final HolderLookup.Provider registries;
  // Tracks exactly what the consumer registered, in registration order, so
  // run() stays mod-scoped (vanilla's private `map` is unreadable from here,
  // and its run() iterates the whole block registry).
  private final Map<ResourceKey<LootTable>, LootTable.Builder> tables = new LinkedHashMap<>();

  protected AllayBlockLootProvider(ModOutput output, CompletableFuture<HolderLookup.Provider> registries) {
    this(output, registries.join());
  }

  private AllayBlockLootProvider(ModOutput output, HolderLookup.Provider registries) {
    // Mirrors BlockLootSubProvider ctor:
    // (Set<Item> explosionResistant, FeatureFlagSet enabledFeatures, LootTableSubProvider.Context output).
    // explosionResistant is empty by default (consumers rarely need it); enabledFeatures is
    // the vanilla feature set so Block#isEnabled checks pass for normal blocks.
    super(Set.of(), FeatureFlags.VANILLA_SET, new CollectingContext(registries));
    this.modOutput = output;
    this.registries = registries;
  }

  /** The consumer override: register block loot via the inherited vanilla helpers. */
  @Override
  protected abstract void generate();

  // Record every table the consumer adds so we can emit a mod-scoped set without
  // touching vanilla's private map or iterating the whole block registry.
  @Override
  protected void add(Block block, LootTable.Builder builder) {
    super.add(block, builder);
    ResourceKey<LootTable> key = block.getLootTable()
        .orElseThrow(() -> new IllegalStateException("Block " + block + " does not have a loot table"));
    this.tables.put(key, builder);
  }

  // Mod-scoped replacement for BlockLootSubProvider#run(): run the consumer's
  // generate(), then hand ONLY what was registered to the context — no
  // whole-registry iteration, no missing/leftover validation.
  @Override
  public void run() {
    this.tables.clear();
    this.generate();
    this.tables.forEach(this.output::accept);
  }

  @Override
  public CompletableFuture<?> run(CachedOutput cache) {
    CollectingContext context = (CollectingContext) this.output;
    context.tables.clear();
    this.run();
    PackOutput.PathProvider pathProvider = this.modOutput.createRegistryElementsPathProvider(Registries.LOOT_TABLE);
    List<CompletableFuture<?>> tasks = new ArrayList<>();
    context.tables.forEach((key, table) ->
        tasks.add(DataProvider.saveStable(
            cache, this.registries, LootTable.DIRECT_CODEC, table, pathProvider.json(key.identifier()))));
    return CompletableFuture.allOf(tasks.toArray(CompletableFuture[]::new));
  }

  @Override
  public String getName() {
    return "Block Loot Tables (" + this.modOutput.modId() + ")";
  }

  // Mirrors the anonymous Context vanilla's LootTableProvider#run builds
  // (random-sequence id + BLOCK param set), but collects instead of registering.
  private static final class CollectingContext implements LootTableSubProvider.Context {
    private final HolderLookup.Provider registries;
    private final Map<ResourceKey<LootTable>, LootTable> tables = new LinkedHashMap<>();

    private CollectingContext(HolderLookup.Provider registries) {
      this.registries = registries;
    }

    @Override
    public Holder.Reference<LootTable> accept(ResourceKey<LootTable> key, LootTable.Builder builder) {
      LootTable table = builder.setRandomSequence(key.identifier()).setParamSet(LootContextParamSets.BLOCK).build();
      if (this.tables.putIfAbsent(key, table) != null) {
        throw new IllegalStateException("Duplicate loot table " + key.identifier());
      }
      return Holder.Reference.createStandAlone(this.registries.lookupOrThrow(Registries.LOOT_TABLE), key);
    }

    @Override
    public <S> HolderGetter<S> lookup(ResourceKey<? extends Registry<? extends S>> key) {
      return this.registries.lookupOrThrow(key);
    }

    @Override
    public <S> Stream<Holder.Reference<S>> listContextElements(ResourceKey<? extends Registry<? extends S>> key) {
      return this.registries.lookupOrThrow(key).listElements();
    }
  }
}
