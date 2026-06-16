package me.roundaround.trove.datagen.provider;

import com.google.common.collect.Sets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import me.roundaround.trove.datagen.ModOutput;
import net.minecraft.advancements.Advancement;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.triggers.CriteriaTriggers;
import net.minecraft.advancements.triggers.ImpossibleTrigger;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.CachedOutput;
import net.minecraft.data.DataProvider;
import net.minecraft.data.PackOutput;
import net.minecraft.data.recipes.RecipeBuilder;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.data.recipes.RecipeProvider;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.crafting.Recipe;
import org.jspecify.annotations.Nullable;

/**
 * Loader-neutral recipe datagen helper. Vanilla
 * {@link net.minecraft.data.recipes.RecipeProvider.Runner} (RecipeProvider.java:861)
 * owns all the RecipeOutput plumbing (advancement wiring, dedup, save to the
 * RECIPE / ADVANCEMENT element path providers), but it is a {@code protected
 * abstract static class} — inaccessible from another package. So this re-hosts
 * Runner's {@code run()} body verbatim (RecipeProvider.java:870-925) as a direct
 * {@link DataProvider}. The consumer overrides
 * {@link #createRecipeProvider(HolderLookup.Provider, RecipeOutput)} and returns
 * a {@link Provider} whose {@code buildRecipes()} emits the mod's recipes,
 * exactly as it would for vanilla's Runner.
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
  private final PackOutput packOutput;
  private final CompletableFuture<HolderLookup.Provider> registries;
  private final String modId;

  // Mirrors RecipeProvider.Runner ctor (RecipeProvider.java:865):
  // (PackOutput, CompletableFuture<HolderLookup.Provider>).
  protected AllayRecipeProvider(ModOutput output, CompletableFuture<HolderLookup.Provider> registries) {
    this.packOutput = output;
    this.registries = registries;
    this.modId = output.modId();
  }

  // Re-hosts RecipeProvider.Runner#run (RecipeProvider.java:870-925) verbatim:
  // builds the anonymous RecipeOutput that dedupes, saves recipes to the RECIPE
  // element path provider and advancements to the ADVANCEMENT element path
  // provider, then invokes the consumer's buildRecipes().
  @Override
  public final CompletableFuture<?> run(CachedOutput cache) {
    return this.registries.thenCompose(registries -> {
      final PackOutput.PathProvider recipePathProvider =
          this.packOutput.createRegistryElementsPathProvider(Registries.RECIPE);
      final PackOutput.PathProvider advancementPathProvider =
          this.packOutput.createRegistryElementsPathProvider(Registries.ADVANCEMENT);
      final Set<ResourceKey<Recipe<?>>> allRecipes = Sets.newHashSet();
      final List<CompletableFuture<?>> tasks = new ArrayList<>();
      RecipeOutput recipeOutput = new RecipeOutput() {
        @Override
        public void accept(ResourceKey<Recipe<?>> id, Recipe<?> recipe, @Nullable AdvancementHolder advancementHolder) {
          if (!allRecipes.add(id)) {
            throw new IllegalStateException("Duplicate recipe " + id.identifier());
          }
          this.saveRecipe(id, recipe);
          if (advancementHolder != null) {
            this.saveAdvancement(advancementHolder);
          }
        }

        @Override
        public Advancement.Builder advancement() {
          return Advancement.Builder.recipeAdvancement().parent(RecipeBuilder.ROOT_RECIPE_ADVANCEMENT);
        }

        @Override
        public void includeRootAdvancement() {
          AdvancementHolder root = Advancement.Builder.recipeAdvancement()
              .addCriterion("impossible", CriteriaTriggers.IMPOSSIBLE.createCriterion(new ImpossibleTrigger.TriggerInstance()))
              .build(RecipeBuilder.ROOT_RECIPE_ADVANCEMENT);
          this.saveAdvancement(root);
        }

        private void saveRecipe(ResourceKey<Recipe<?>> id, Recipe<?> recipe) {
          tasks.add(DataProvider.saveStable(cache, registries, Recipe.CODEC, recipe, recipePathProvider.json(id.identifier())));
        }

        private void saveAdvancement(AdvancementHolder advancementHolder) {
          tasks.add(DataProvider.saveStable(
              cache, registries, Advancement.CODEC, advancementHolder.value(), advancementPathProvider.json(advancementHolder.id())));
        }
      };
      this.createRecipeProvider(registries, recipeOutput).buildRecipes();
      return CompletableFuture.allOf(tasks.toArray(CompletableFuture[]::new));
    });
  }

  @Override
  public final String getName() {
    return "Recipes (" + this.modId + ")";
  }

  // Mirrors RecipeProvider.Runner#createRecipeProvider (RecipeProvider.java:927):
  // protected abstract RecipeProvider createRecipeProvider(HolderLookup.Provider, RecipeOutput).
  // Returns the public Provider subclass so the re-hosted run() can invoke
  // buildRecipes() (vanilla's is protected and unreachable cross-package).
  protected abstract Provider createRecipeProvider(HolderLookup.Provider registries, RecipeOutput output);

  /**
   * Public extension point the consumer subclasses. Identical to a vanilla
   * {@link RecipeProvider} subclass except {@code buildRecipes()} is widened to
   * {@code public} so the loader-neutral wrapper above can drive it from another
   * package.
   */
  public abstract static class Provider extends RecipeProvider {
    protected Provider(HolderLookup.Provider registries, RecipeOutput output) {
      super(registries, output);
    }

    @Override
    public abstract void buildRecipes();
  }
}
