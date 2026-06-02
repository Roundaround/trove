package me.roundaround.trove.datagen;

import net.minecraft.core.RegistrySetBuilder;

/**
 * Loader-neutral datagen entrypoint. A consumer class annotated with
 * {@code me.roundaround.allay.api.DataGen} and implementing this interface is
 * discovered by Allay's bytecode scan and invoked by {@link DatagenLauncher}
 * at {@code runData} time. Implementations MUST have a public no-arg constructor.
 */
@FunctionalInterface
public interface AllayDataGenerator {
  /** Register providers against the given pack. Called once per run. */
  void onInitializeDataGenerator(Pack pack);

  /**
   * Optional hook to contribute dynamic-registry entries. Reserved for a future
   * release; the v1 launcher uses the vanilla registry lookup and does not apply
   * custom registry sets.
   */
  default void buildRegistry(RegistrySetBuilder builder) {}
}
