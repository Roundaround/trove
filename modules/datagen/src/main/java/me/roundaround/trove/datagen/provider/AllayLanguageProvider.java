package me.roundaround.trove.datagen.provider;

import com.google.gson.JsonObject;
import java.nio.file.Path;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import me.roundaround.trove.datagen.ModOutput;
import net.minecraft.core.HolderLookup;
import net.minecraft.data.CachedOutput;
import net.minecraft.data.DataProvider;
import net.minecraft.data.PackOutput;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;

/**
 * Loader-neutral language (translation) datagen helper. Implements
 * {@link DataProvider} directly — there is no vanilla base for lang generation.
 * Shape mirrors Fabric's FabricLanguageProvider: collect into a sorted map, then
 * write {@code assets/<modId>/lang/<code>.json} via
 * {@link DataProvider#saveStable(CachedOutput, com.google.gson.JsonElement, Path)}.
 * The consumer overrides
 * {@link #generateTranslations(HolderLookup.Provider, TranslationBuilder)}.
 */
public abstract class AllayLanguageProvider implements DataProvider {
  private final ModOutput output;
  private final String languageCode;
  private final CompletableFuture<HolderLookup.Provider> registries;

  protected AllayLanguageProvider(
      ModOutput output, String languageCode, CompletableFuture<HolderLookup.Provider> registries) {
    this.output = output;
    this.languageCode = languageCode;
    this.registries = registries;
  }

  /** The consumer override: add translation entries via the builder. */
  public abstract void generateTranslations(HolderLookup.Provider registries, TranslationBuilder builder);

  @Override
  public CompletableFuture<?> run(CachedOutput cache) {
    TreeMap<String, String> entries = new TreeMap<>();
    return this.registries.thenCompose(lookup -> {
      this.generateTranslations(lookup, (TranslationBuilder) (key, value) -> {
        Objects.requireNonNull(key, "translation key");
        Objects.requireNonNull(value, "translation value");
        if (entries.containsKey(key)) {
          throw new IllegalStateException("Duplicate translation key: " + key);
        }
        entries.put(key, value);
      });

      JsonObject json = new JsonObject();
      for (Map.Entry<String, String> entry : entries.entrySet()) {
        json.addProperty(entry.getKey(), entry.getValue());
      }

      Path path = this.output
          .createPathProvider(PackOutput.Target.RESOURCE_PACK, "lang")
          .json(Identifier.fromNamespaceAndPath(this.output.modId(), this.languageCode));
      return DataProvider.saveStable(cache, json, path);
    });
  }

  @Override
  public String getName() {
    return "Language (" + this.languageCode + ", " + this.output.modId() + ")";
  }

  /** Consumer-facing builder. The String overload is the SAM; the rest are convenience defaults. */
  @FunctionalInterface
  public interface TranslationBuilder {
    void add(String translationKey, String value);

    default void add(Item item, String value) {
      this.add(item.getDescriptionId(), value);
    }

    default void add(Block block, String value) {
      this.add(block.getDescriptionId(), value);
    }

    default void add(EntityType<?> entityType, String value) {
      this.add(entityType.getDescriptionId(), value);
    }
  }
}
