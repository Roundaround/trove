package me.roundaround.trove.datagen;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.minecraft.SharedConstants;
import net.minecraft.core.HolderLookup;
import net.minecraft.data.DataGenerator;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.Util;

/**
 * Loader-neutral datagen entry point. Invoked by Allay's {@code runData}
 * JavaExec task against the vanilla game classpath (NO loader). Contract:
 *   --output <dir>   the generated-resources root
 *   --mod-id <id>    the consuming mod's id
 *   --providers <comma-separated FQNs of @DataGen classes Allay discovered>
 * Each provider FQN must name a public no-arg-constructable class implementing
 * {@link AllayDataGenerator}.
 */
public final class DatagenLauncher {
  private DatagenLauncher() {}

  public static void main(String[] args) throws Exception {
    Path output = null;
    String modId = null;
    List<String> providerFqns = new ArrayList<>();
    for (int i = 0; i < args.length; i++) {
      switch (args[i]) {
        case "--output" -> output = Paths.get(args[++i]);
        case "--mod-id" -> modId = args[++i];
        case "--providers" -> {
          for (String fqn : args[++i].split(",")) {
            if (!fqn.isBlank()) {
              providerFqns.add(fqn.trim());
            }
          }
        }
        default -> {}
      }
    }
    if (output == null || modId == null) {
      throw new IllegalArgumentException(
          "DatagenLauncher requires --output <dir> and --mod-id <id>");
    }

    SharedConstants.tryDetectVersion();
    Bootstrap.bootStrap();

    List<AllayDataGenerator> providers = new ArrayList<>();
    for (String fqn : providerFqns) {
      providers.add((AllayDataGenerator) Class.forName(fqn).getDeclaredConstructor().newInstance());
    }

    // World-layer registries first, then the reloadable layer (loot tables,
    // recipes, advancements, predicates, ...) built on top; providers get the
    // superset so every registry-backed reference resolves.
    CompletableFuture<HolderLookup.Provider> worldRegistries =
        CompletableFuture.supplyAsync(VanillaRegistries::createWorldLookup, Util.backgroundExecutor());
    CompletableFuture<HolderLookup.Provider> registries =
        worldRegistries.thenApplyAsync(VanillaRegistries::createReloadableLookup, Util.backgroundExecutor());

    DataGenerator generator = new DataGenerator.Uncached(output);
    Pack pack = new Pack(generator.getVanillaPack(true), modId, registries);
    for (AllayDataGenerator provider : providers) {
      provider.onInitializeDataGenerator(pack);
    }
    generator.run();
    Util.shutdownExecutors();
  }
}
