package me.roundaround.trove.config.value;

import java.util.Arrays;

/**
 * Trove's wrapper around Mojang's {@link net.minecraft.world.level.GameType}
 * enum so it satisfies {@link EnumValue} (i18n key + ordering helpers) for
 * the config-gui cycle-control surface. Named to match the underlying
 * vanilla type ({@code GameType}, not the Yarn-flavored {@code GameMode}
 * the predecessor used) per the TR-016 audit.
 */
public enum GameType implements EnumValue<GameType> {
  SURVIVAL(net.minecraft.world.level.GameType.SURVIVAL),
  CREATIVE(net.minecraft.world.level.GameType.CREATIVE),
  ADVENTURE(net.minecraft.world.level.GameType.ADVENTURE),
  SPECTATOR(net.minecraft.world.level.GameType.SPECTATOR);

  private final String id;
  private final net.minecraft.world.level.GameType vanillaGameType;

  GameType(net.minecraft.world.level.GameType vanillaGameType) {
    this.id = vanillaGameType.getName();
    this.vanillaGameType = vanillaGameType;
  }

  @Override
  public String getId() {
    return this.id;
  }

  @Override
  public String getI18nKey(String modId) {
    // Vanilla Minecraft's display-name translation key for game modes is
    // historically `selectWorld.gameMode.<id>` — keep the key string as-is
    // (it references vanilla MC's translation entries, not Trove's own).
    return "selectWorld.gameMode." + this.id;
  }

  @Override
  public GameType getFromId(String id) {
    return Arrays.stream(GameType.values()).filter(gameType -> gameType.id.equals(id)).findFirst().orElse(getDefault());
  }

  @Override
  public GameType getNext() {
    return values()[(this.ordinal() + 1) % values().length];
  }

  @Override
  public GameType getPrev() {
    return values()[(this.ordinal() + values().length - 1) % values().length];
  }

  public net.minecraft.world.level.GameType getVanillaGameType() {
    return this.vanillaGameType;
  }

  public static GameType getDefault() {
    return SURVIVAL;
  }
}
