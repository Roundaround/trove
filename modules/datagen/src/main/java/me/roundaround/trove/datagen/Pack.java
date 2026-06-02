package me.roundaround.trove.datagen;

import java.util.concurrent.CompletableFuture;
import net.minecraft.core.HolderLookup;
import net.minecraft.data.DataGenerator;
import net.minecraft.data.DataProvider;

/**
 * Thin wrapper over {@link DataGenerator.PackGenerator} carrying the mod id and
 * the shared registry-lookup future. Mirrors Fabric's FabricDataGenerator.Pack:
 * two addProvider overloads, one for providers that only need the mod-aware
 * output, one for providers that also need the registries future.
 */
public final class Pack {
  private final DataGenerator.PackGenerator delegate;
  private final String modId;
  private final CompletableFuture<HolderLookup.Provider> registries;

  public Pack(
      DataGenerator.PackGenerator delegate,
      String modId,
      CompletableFuture<HolderLookup.Provider> registries) {
    this.delegate = delegate;
    this.modId = modId;
    this.registries = registries;
  }

  public String modId() {
    return this.modId;
  }

  public CompletableFuture<HolderLookup.Provider> registries() {
    return this.registries;
  }

  /** For providers needing only the mod-aware output (e.g. models). */
  public <T extends DataProvider> T addProvider(Factory<T> factory) {
    return this.delegate.addProvider(output -> factory.create(new ModOutput(output, this.modId)));
  }

  /** For providers needing the registries future too (tags, recipes, loot, lang). */
  public <T extends DataProvider> T addProvider(RegistryFactory<T> factory) {
    return this.delegate.addProvider(output -> factory.create(new ModOutput(output, this.modId), this.registries));
  }

  @FunctionalInterface
  public interface Factory<T extends DataProvider> {
    T create(ModOutput output);
  }

  @FunctionalInterface
  public interface RegistryFactory<T extends DataProvider> {
    T create(ModOutput output, CompletableFuture<HolderLookup.Provider> registries);
  }
}
