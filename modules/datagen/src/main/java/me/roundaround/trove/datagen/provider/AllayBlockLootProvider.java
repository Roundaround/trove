package me.roundaround.trove.datagen.provider;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import me.roundaround.trove.datagen.ModOutput;
import net.minecraft.core.HolderLookup;
import net.minecraft.data.CachedOutput;
import net.minecraft.data.DataProvider;
import net.minecraft.data.loot.BlockLootSubProvider;
import net.minecraft.data.loot.LootTableProvider;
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
 * those helpers are in scope, and it ALSO implements {@link DataProvider} by
 * delegating to a {@link LootTableProvider} wired with a single
 * {@link LootTableProvider.SubProviderEntry}(this, {@link LootContextParamSets#BLOCK}).
 *
 * <p>Mod-scoping: vanilla {@link BlockLootSubProvider#generate(BiConsumer)}
 * iterates EVERY block in the registry and throws unless every registered loot
 * table belongs to a vanilla block and every vanilla-block loot table was
 * produced. That whole-registry contract is wrong for a mod, so this overrides
 * {@code generate(BiConsumer)} to emit ONLY the tables the consumer registered
 * (tracked locally as {@code add(...)} is called), with no missing-table or
 * leftover-table validation against the full block registry.
 */
public abstract class AllayBlockLootProvider extends BlockLootSubProvider implements DataProvider {
  private final LootTableProvider delegate;
  private final String modId;
  // Tracks exactly what the consumer registered, in registration order, so
  // generate(BiConsumer) stays mod-scoped (vanilla's private `map` is unreadable
  // from here, and its generate() iterates the whole block registry).
  private final Map<ResourceKey<LootTable>, LootTable.Builder> tables = new LinkedHashMap<>();

  protected AllayBlockLootProvider(ModOutput output, CompletableFuture<HolderLookup.Provider> registries) {
    // Mirrors BlockLootSubProvider ctor (BlockLootSubProvider.java:123):
    // (Set<Item> explosionResistant, FeatureFlagSet enabledFeatures, HolderLookup.Provider registries).
    // explosionResistant is empty by default (consumers rarely need it); enabledFeatures is
    // the vanilla feature set so Block#isEnabled checks pass for normal blocks.
    super(Set.of(), FeatureFlags.VANILLA_SET, registries.join());
    this.modId = output.modId();
    // Mirrors LootTableProvider ctor (LootTableProvider.java:42):
    // (PackOutput, Set<ResourceKey<LootTable>> requiredTables, List<SubProviderEntry>,
    //  CompletableFuture<HolderLookup.Provider>). requiredTables is empty: a mod-scoped
    // provider has no whole-pack completeness requirement.
    // SubProviderEntry (LootTableProvider.java:112): (Function<HolderLookup.Provider, LootTableSubProvider>, ContextKeySet).
    this.delegate = new LootTableProvider(
        output,
        Set.of(),
        List.of(new LootTableProvider.SubProviderEntry(provider -> this, LootContextParamSets.BLOCK)),
        registries);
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

  // Mod-scoped replacement for BlockLootSubProvider#generate(BiConsumer)
  // (BlockLootSubProvider.java:721): run the consumer's generate(), then emit
  // ONLY what was registered — no whole-registry iteration, no missing/leftover
  // validation.
  @Override
  public void generate(BiConsumer<ResourceKey<LootTable>, LootTable.Builder> output) {
    this.tables.clear();
    this.generate();
    this.tables.forEach(output);
  }

  @Override
  public CompletableFuture<?> run(CachedOutput cache) {
    return this.delegate.run(cache);
  }

  @Override
  public String getName() {
    return "Block Loot Tables (" + this.modId + ")";
  }
}
