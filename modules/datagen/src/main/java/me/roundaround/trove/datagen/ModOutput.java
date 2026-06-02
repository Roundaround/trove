package me.roundaround.trove.datagen;

import net.minecraft.data.PackOutput;

/**
 * Loader-neutral analog of Fabric's FabricDataOutput: a {@link PackOutput} that
 * also carries the mod id so providers can namespace their output to the mod
 * without a loader-specific ModContainer.
 */
public final class ModOutput extends PackOutput {
  private final String modId;

  public ModOutput(PackOutput parent, String modId) {
    super(parent.getOutputFolder());
    this.modId = modId;
  }

  public String modId() {
    return this.modId;
  }
}
