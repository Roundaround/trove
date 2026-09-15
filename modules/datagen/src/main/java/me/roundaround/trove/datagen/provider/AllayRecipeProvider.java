package me.roundaround.trove.datagen.provider;

import com.google.gson.JsonElement;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.Lifecycle;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;
import me.roundaround.trove.datagen.ModOutput;
import net.minecraft.advancements.Advancement;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BootstrapRegistry;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.CachedOutput;
import net.minecraft.data.DataProvider;
import net.minecraft.data.PackOutput;
import net.minecraft.data.recipes.RecipeProvider;
import net.minecraft.data.worldgen.BootstrapContext;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.crafting.Recipe;

/**
 * Loader-neutral recipe datagen helper. Since 26.3 recipes and advancements are
 * reloadable registries: a vanilla {@link RecipeProvider} is fed a
 * {@link BootstrapContext} for each and registers into them, and the registry
 * dump (not the provider) writes the JSON. Vanilla's dump is whole-registry, so
 * this re-hosts the two halves as a direct {@link DataProvider}: it supplies
 * collecting contexts, runs the consumer's {@code buildRecipes()}, then encodes
 * ONLY what was registered into {@code data/<modId>/recipe/} and
 * {@code data/<modId>/advancement/}.
 *
 * <p>Vanilla's {@link RecipeProvider#buildRecipes()} is {@code protected}, so a
 * cross-package caller cannot invoke it on a bare {@link RecipeProvider}. The
 * consumer therefore extends the public {@link Provider} subclass below, which
 * widens {@code buildRecipes()} to {@code public} (the same trick Fabric's
 * FabricRecipeProvider uses). The consumer's class body is otherwise identical
 * to a vanilla {@code RecipeProvider} subclass: it has every inherited recipe
 * helper in scope.
 */
public abstract class AllayRecipeProvider implements DataProvider {
  private final ModOutput output;
  private final CompletableFuture<HolderLookup.Provider> registries;

  protected AllayRecipeProvider(ModOutput output, CompletableFuture<HolderLookup.Provider> registries) {
    this.output = output;
    this.registries = registries;
  }

  @Override
  public final CompletableFuture<?> run(CachedOutput cache) {
    return this.registries.thenCompose(registries -> {
      CollectingContext<Recipe<?>> recipes = new CollectingContext<>(registries, Registries.RECIPE);
      CollectingContext<Advancement> advancements = new CollectingContext<>(registries, Registries.ADVANCEMENT);
      this.createRecipeProvider(registries, recipes, advancements).buildRecipes();

      // Recipes reference advancements (and vice versa) by holder, so the
      // serialization context must resolve the just-collected entries too.
      RegistryOps<JsonElement> ops = RegistryOps.create(JsonOps.INSTANCE, new RegistryOps.RegistryInfoLookup() {
        @Override
        @SuppressWarnings("unchecked")
        public <T> Optional<HolderGetter<T>> lookup(ResourceKey<? extends Registry<? extends T>> key) {
          if (key.equals(Registries.RECIPE)) {
            return Optional.of((HolderGetter<T>) recipes.lookup);
          }
          if (key.equals(Registries.ADVANCEMENT)) {
            return Optional.of((HolderGetter<T>) advancements.lookup);
          }
          return registries.lookup(key).map(lookup -> lookup);
        }
      });

      List<CompletableFuture<?>> tasks = new ArrayList<>();
      tasks.add(recipes.save(cache, ops, Recipe.DIRECT_CODEC, this.output.createRegistryElementsPathProvider(Registries.RECIPE)));
      tasks.add(advancements.save(cache, ops, Advancement.CODEC, this.output.createRegistryElementsPathProvider(Registries.ADVANCEMENT)));
      return CompletableFuture.allOf(tasks.toArray(CompletableFuture[]::new));
    });
  }

  @Override
  public final String getName() {
    return "Recipes (" + this.output.modId() + ")";
  }

  // Mirrors RecipeProvider.Runner#createRecipeProvider:
  // protected abstract RecipeProvider createRecipeProvider(HolderLookup.Provider, BootstrapContext<Recipe<?>>, BootstrapContext<Advancement>).
  // Returns the public Provider subclass so the re-hosted run() can invoke
  // buildRecipes() (vanilla's is protected and unreachable cross-package).
  protected abstract Provider createRecipeProvider(
      HolderLookup.Provider registries, BootstrapContext<Recipe<?>> recipes, BootstrapContext<Advancement> advancements);

  /**
   * Public extension point the consumer subclasses. Identical to a vanilla
   * {@link RecipeProvider} subclass except {@code buildRecipes()} is widened to
   * {@code public} so the loader-neutral wrapper above can drive it from another
   * package.
   */
  public abstract static class Provider extends RecipeProvider {
    protected Provider(BootstrapContext<Recipe<?>> recipes, BootstrapContext<Advancement> advancements) {
      super(recipes, advancements);
    }

    @Override
    public abstract void buildRecipes();
  }

  // A BootstrapContext that collects registrations for one registry and answers
  // lookups of that registry with a vanilla BootstrapRegistry (lazy holders, so
  // forward references between recipes and advancements resolve).
  private static final class CollectingContext<T> implements BootstrapContext<T> {
    private final HolderLookup.Provider registries;
    private final ResourceKey<? extends Registry<T>> registryKey;
    private final BootstrapRegistry<T> lookup;
    private final Map<ResourceKey<T>, T> entries = new LinkedHashMap<>();

    private CollectingContext(HolderLookup.Provider registries, ResourceKey<? extends Registry<T>> registryKey) {
      this.registries = registries;
      this.registryKey = registryKey;
      this.lookup = new BootstrapRegistry<>(registryKey, Lifecycle.stable());
    }

    @Override
    public Holder.Reference<T> register(ResourceKey<T> key, T value) {
      if (this.entries.putIfAbsent(key, value) != null) {
        throw new IllegalStateException("Duplicate registration for " + key.identifier());
      }
      return this.lookup.getOrThrow(key);
    }

    @Override
    @SuppressWarnings("unchecked")
    public <S> HolderGetter<S> lookup(ResourceKey<? extends Registry<? extends S>> key) {
      if (key.equals(this.registryKey)) {
        return (HolderGetter<S>) this.lookup;
      }
      return this.registries.lookupOrThrow(key);
    }

    @Override
    public <S> Stream<Holder.Reference<S>> listContextElements(ResourceKey<? extends Registry<? extends S>> key) {
      return this.registries.lookupOrThrow(key).listElements();
    }

    private CompletableFuture<?> save(CachedOutput cache, RegistryOps<JsonElement> ops, Codec<T> codec, PackOutput.PathProvider pathProvider) {
      List<CompletableFuture<?>> tasks = new ArrayList<>();
      this.entries.forEach((key, value) -> {
        JsonElement json = codec.encodeStart(ops, value).getOrThrow(IllegalStateException::new);
        tasks.add(DataProvider.saveStable(cache, json, pathProvider.json(key.identifier())));
      });
      return CompletableFuture.allOf(tasks.toArray(CompletableFuture[]::new));
    }
  }
}
