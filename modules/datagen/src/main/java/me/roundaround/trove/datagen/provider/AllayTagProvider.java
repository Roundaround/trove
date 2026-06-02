package me.roundaround.trove.datagen.provider;

import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import me.roundaround.trove.datagen.ModOutput;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.tags.IntrinsicHolderTagsProvider;
import net.minecraft.data.tags.TagAppender;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;

/**
 * Loader-neutral tag datagen helper. Extends vanilla
 * {@link IntrinsicHolderTagsProvider} so {@code tag(key).add(instance)} works
 * directly with registry objects (the intrinsic key extractor maps each instance
 * back to its {@link ResourceKey}). The consumer overrides
 * {@link #addTags(HolderLookup.Provider)} and uses the (re-exposed) protected
 * {@link #tag(TagKey)} helper.
 *
 * @param <T> the registry element type (e.g. Block, Item)
 */
public abstract class AllayTagProvider<T> extends IntrinsicHolderTagsProvider<T> {
  // Mirrors IntrinsicHolderTagsProvider ctor (IntrinsicHolderTagsProvider.java:15-23):
  // (PackOutput, ResourceKey<? extends Registry<T>>, CompletableFuture<HolderLookup.Provider>,
  //  Function<T, ResourceKey<T>>).
  protected AllayTagProvider(
      ModOutput output,
      ResourceKey<? extends Registry<T>> registryKey,
      CompletableFuture<HolderLookup.Provider> registries,
      Function<T, ResourceKey<T>> keyExtractor) {
    super(output, registryKey, registries, keyExtractor);
  }

  /** The consumer override: register tag entries here. */
  @Override
  protected abstract void addTags(HolderLookup.Provider registries);

  /** Re-expose the inherited protected helper so subclasses in this package's API can call it. */
  @Override
  protected TagAppender<T, T> tag(TagKey<T> tag) {
    return super.tag(tag);
  }

  /** Convenience subclass pinning the BLOCK registry + intrinsic key extractor. */
  public abstract static class Blocks extends AllayTagProvider<Block> {
    protected Blocks(ModOutput output, CompletableFuture<HolderLookup.Provider> registries) {
      super(output, Registries.BLOCK, registries, block -> block.builtInRegistryHolder().key());
    }
  }

  /** Convenience subclass pinning the ITEM registry + intrinsic key extractor. */
  public abstract static class Items extends AllayTagProvider<Item> {
    protected Items(ModOutput output, CompletableFuture<HolderLookup.Provider> registries) {
      super(output, Registries.ITEM, registries, item -> item.builtInRegistryHolder().key());
    }
  }
}
