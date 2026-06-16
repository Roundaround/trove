package me.roundaround.trove.datagen.provider;

import java.util.concurrent.CompletableFuture;
import me.roundaround.trove.datagen.ModOutput;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.tags.TagAppender;
import net.minecraft.data.tags.TagsProvider;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;

/**
 * Loader-neutral tag datagen helper. Extends vanilla {@link TagsProvider}; the
 * consumer overrides {@link #addTags(HolderLookup.Provider)} and uses the
 * (re-exposed) protected {@link #tag(TagKey)} helper to add entries by
 * {@link ResourceKey}.
 *
 * <p>MC 26.2 dropped {@code IntrinsicHolderTagsProvider} and its add-by-instance
 * ergonomics: {@link TagAppender} no longer carries a key extractor, so entries
 * are added by {@code ResourceKey} (e.g. {@code item.builtInRegistryHolder().key()})
 * rather than by the registry object directly.
 *
 * @param <T> the registry element type (e.g. Block, Item)
 */
public abstract class AllayTagProvider<T> extends TagsProvider<T> {
  // Mirrors TagsProvider ctor:
  // (PackOutput, ResourceKey<? extends Registry<T>>, CompletableFuture<HolderLookup.Provider>).
  protected AllayTagProvider(
      ModOutput output,
      ResourceKey<? extends Registry<T>> registryKey,
      CompletableFuture<HolderLookup.Provider> registries) {
    super(output, registryKey, registries);
  }

  /** The consumer override: register tag entries here. */
  @Override
  protected abstract void addTags(HolderLookup.Provider registries);

  /** Re-expose the inherited protected helper so subclasses in this package's API can call it. */
  @Override
  protected TagAppender<T> tag(TagKey<T> tag) {
    return super.tag(tag);
  }

  /** Convenience subclass pinning the BLOCK registry. */
  public abstract static class Blocks extends AllayTagProvider<Block> {
    protected Blocks(ModOutput output, CompletableFuture<HolderLookup.Provider> registries) {
      super(output, Registries.BLOCK, registries);
    }
  }

  /** Convenience subclass pinning the ITEM registry. */
  public abstract static class Items extends AllayTagProvider<Item> {
    protected Items(ModOutput output, CompletableFuture<HolderLookup.Provider> registries) {
      super(output, Registries.ITEM, registries);
    }
  }
}
