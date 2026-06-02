package me.roundaround.trove.datagen.provider;

import com.google.common.collect.Maps;
import com.google.gson.JsonElement;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import me.roundaround.trove.datagen.ModOutput;
import net.minecraft.client.data.models.BlockModelGenerators;
import net.minecraft.client.data.models.ItemModelGenerators;
import net.minecraft.client.data.models.ItemModelOutput;
import net.minecraft.client.data.models.blockstates.BlockModelDefinitionGenerator;
import net.minecraft.client.data.models.model.ModelInstance;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelDispatcher;
import net.minecraft.client.renderer.item.ClientItem;
import net.minecraft.client.renderer.item.ItemModel;
import net.minecraft.data.CachedOutput;
import net.minecraft.data.DataProvider;
import net.minecraft.data.PackOutput;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;

/**
 * Loader-neutral model datagen helper. Implements {@link DataProvider} directly
 * rather than subclassing vanilla
 * {@link net.minecraft.client.data.models.ModelProvider} — that class keeps its
 * collectors and path providers private, and (critically) runs a whole-registry
 * validation pass that demands a blockstate/item-model definition for EVERY
 * vanilla block and item. A mod-scoped provider must emit ONLY what the consumer
 * generated, so this re-implements vanilla's three collectors verbatim minus the
 * {@code validate()} / {@code finalizeAndValidate()} calls. (Fabric achieves the
 * same scoping with a mixin onto ModExperimentalModelProvider; we can't ship a
 * mixin from a loader-neutral jar, so we re-host the collector logic instead.)
 *
 * <p>The consumer subclasses this and overrides
 * {@link #generateBlockStateModels(BlockModelGenerators)} and
 * {@link #generateItemModels(ItemModelGenerators)}, calling the vanilla
 * generator helpers exactly as they would inside vanilla's BlockModelGenerators
 * / ItemModelGenerators.
 */
public abstract class AllayModelProvider implements DataProvider {
  private final PackOutput.PathProvider blockStatePathProvider;
  private final PackOutput.PathProvider itemInfoPathProvider;
  private final PackOutput.PathProvider modelPathProvider;
  private final String modId;

  protected AllayModelProvider(ModOutput output) {
    // Mirrors vanilla ModelProvider ctor (ModelProvider.java:38-42).
    this.blockStatePathProvider = output.createPathProvider(PackOutput.Target.RESOURCE_PACK, "blockstates");
    this.itemInfoPathProvider = output.createPathProvider(PackOutput.Target.RESOURCE_PACK, "items");
    this.modelPathProvider = output.createPathProvider(PackOutput.Target.RESOURCE_PACK, "models");
    this.modId = output.modId();
  }

  /** Override to register blockstate + block models, as in vanilla BlockModelGenerators#run. */
  public abstract void generateBlockStateModels(BlockModelGenerators generators);

  /** Override to register item models, as in vanilla ItemModelGenerators#run. */
  public abstract void generateItemModels(ItemModelGenerators generators);

  @Override
  public CompletableFuture<?> run(CachedOutput cache) {
    ItemInfoCollector itemModels = new ItemInfoCollector();
    BlockStateGeneratorCollector blockStateGenerators = new BlockStateGeneratorCollector();
    SimpleModelCollector simpleModels = new SimpleModelCollector();
    // Mirrors vanilla ModelProvider.java:49-50, but invokes the CONSUMER's
    // generate methods instead of new BlockModelGenerators(...).run().
    this.generateBlockStateModels(new BlockModelGenerators(blockStateGenerators, itemModels, simpleModels));
    this.generateItemModels(new ItemModelGenerators(itemModels, simpleModels));
    // Intentionally NO blockStateGenerators.validate() / itemModels.finalizeAndValidate():
    // mod-scoped output must not require a definition for every vanilla block/item.
    return CompletableFuture.allOf(
        blockStateGenerators.save(cache, this.blockStatePathProvider),
        simpleModels.save(cache, this.modelPathProvider),
        itemModels.save(cache, this.itemInfoPathProvider));
  }

  @Override
  public final String getName() {
    return "Model Definitions (" + this.modId + ")";
  }

  // Re-implements ModelProvider.BlockStateGeneratorCollector (ModelProvider.java:66-93),
  // minus validate().
  private static final class BlockStateGeneratorCollector implements Consumer<BlockModelDefinitionGenerator> {
    private final Map<Block, BlockModelDefinitionGenerator> generators = new HashMap<>();

    @Override
    public void accept(BlockModelDefinitionGenerator generator) {
      Block block = generator.block();
      BlockModelDefinitionGenerator prev = this.generators.put(block, generator);
      if (prev != null) {
        throw new IllegalStateException("Duplicate blockstate definition for " + block);
      }
    }

    public CompletableFuture<?> save(CachedOutput cache, PackOutput.PathProvider pathProvider) {
      Map<Block, BlockStateModelDispatcher> definitions =
          Maps.transformValues(this.generators, BlockModelDefinitionGenerator::create);
      Function<Block, Path> pathGetter =
          block -> pathProvider.json(block.builtInRegistryHolder().key().identifier());
      return DataProvider.saveAll(cache, BlockStateModelDispatcher.CODEC, pathGetter, definitions);
    }
  }

  // Re-implements ModelProvider.ItemInfoCollector (ModelProvider.java:96-147),
  // minus finalizeAndValidate(). Still honors copy() since the consumer may use it.
  private static final class ItemInfoCollector implements ItemModelOutput {
    private final Map<Item, ClientItem> itemInfos = new HashMap<>();
    private final Map<Item, Item> copies = new HashMap<>();

    @Override
    public void accept(Item item, ItemModel.Unbaked model, ClientItem.Properties properties) {
      this.register(item, new ClientItem(model, properties));
    }

    private void register(Item item, ClientItem itemInfo) {
      ClientItem prev = this.itemInfos.put(item, itemInfo);
      if (prev != null) {
        throw new IllegalStateException("Duplicate item model definition for " + item);
      }
    }

    @Override
    public void copy(Item donor, Item acceptor) {
      this.copies.put(acceptor, donor);
    }

    public CompletableFuture<?> save(CachedOutput cache, PackOutput.PathProvider pathProvider) {
      // Resolve copies the consumer requested (vanilla does this inside
      // finalizeAndValidate; we keep the copy resolution but drop the
      // whole-registry missing-definition check).
      this.copies.forEach((acceptor, donor) -> {
        ClientItem donorInfo = this.itemInfos.get(donor);
        if (donorInfo == null) {
          throw new IllegalStateException("Missing donor: " + donor + " -> " + acceptor);
        }
        if (!this.itemInfos.containsKey(acceptor)) {
          this.register(acceptor, donorInfo);
        }
      });
      return DataProvider.saveAll(
          cache,
          ClientItem.CODEC,
          item -> pathProvider.json(item.builtInRegistryHolder().key().identifier()),
          this.itemInfos);
    }
  }

  // Re-implements ModelProvider.SimpleModelCollector (ModelProvider.java:150-163).
  private static final class SimpleModelCollector implements BiConsumer<Identifier, ModelInstance> {
    private final Map<Identifier, ModelInstance> models = new HashMap<>();

    @Override
    public void accept(Identifier id, ModelInstance contents) {
      Supplier<JsonElement> prev = this.models.put(id, contents);
      if (prev != null) {
        throw new IllegalStateException("Duplicate model definition for " + id);
      }
    }

    public CompletableFuture<?> save(CachedOutput cache, PackOutput.PathProvider pathProvider) {
      return DataProvider.saveAll(cache, Supplier::get, pathProvider::json, this.models);
    }
  }
}
