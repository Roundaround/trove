package me.roundaround.trove.config.option;

import me.roundaround.trove.config.ConfigPath;
import me.roundaround.trove.util.Color;

import java.util.List;

/**
 * A {@link Color}-valued option, serialized as its hex string ({@code #RRGGBB},
 * or {@code #AARRGGBB} when {@link Builder#allowAlpha()} is set) — human-editable
 * in every serializer format and byte-compatible with a hex-holding
 * {@link StringConfigOption}, so migrating one to this type needs no config
 * file migration.
 */
public class ColorConfigOption extends ConfigOption<Color> {
  /** The 16 classic Minecraft text colors (the ChatFormatting palette). */
  public static final List<Color> DEFAULT_PRESETS = List.of(
      Color.ofRgb(0x000000),
      Color.ofRgb(0x0000AA),
      Color.ofRgb(0x00AA00),
      Color.ofRgb(0x00AAAA),
      Color.ofRgb(0xAA0000),
      Color.ofRgb(0xAA00AA),
      Color.ofRgb(0xFFAA00),
      Color.ofRgb(0xAAAAAA),
      Color.ofRgb(0x555555),
      Color.ofRgb(0x5555FF),
      Color.ofRgb(0x55FF55),
      Color.ofRgb(0x55FFFF),
      Color.ofRgb(0xFF5555),
      Color.ofRgb(0xFF55FF),
      Color.ofRgb(0xFFFF55),
      Color.ofRgb(0xFFFFFF));

  private final boolean allowAlpha;
  private final List<Color> presets;

  protected ColorConfigOption(Builder builder) {
    super(builder);
    this.allowAlpha = builder.allowAlpha;
    this.presets = List.copyOf(builder.presets);
  }

  /** Whether translucent values are accepted; when false, alpha is pinned to 0xFF. */
  public boolean isAlphaAllowed() {
    return this.allowAlpha;
  }

  /** The swatch presets the picker offers for this option. */
  public List<Color> getPresets() {
    return this.presets;
  }

  @Override
  public Object serialize() {
    return this.getPendingValue().toHex();
  }

  @Override
  public void deserialize(Object data) {
    Color color = switch (data) {
      case String text -> Color.parse(text);
      // Lenient: a bare number is packed ARGB; zeroed alpha bits mean plain RGB.
      case Number number -> (number.intValue() >>> 24) == 0
          ? Color.ofRgb(number.intValue())
          : new Color(number.intValue());
      case null, default -> null;
    };

    if (color == null) {
      this.setDefault();
      return;
    }
    this.setValue(this.allowAlpha ? color : color.withAlpha(0xFF));
  }

  public static Builder builder(ConfigPath path) {
    return new Builder(path);
  }

  public static class Builder extends AbstractBuilder<Color, ColorConfigOption, Builder> {
    private boolean allowAlpha = false;
    private List<Color> presets = DEFAULT_PRESETS;

    private Builder(ConfigPath path) {
      super(path);

      this.setDefaultValue(Color.ofRgb(0xFFFFFF));
    }

    /** Accept translucent values (8-digit hex) and show the picker's alpha strip. */
    public Builder allowAlpha() {
      this.allowAlpha = true;
      return this;
    }

    public Builder setPresets(List<Color> presets) {
      this.presets = presets;
      return this;
    }

    @Override
    protected ColorConfigOption buildInternal() {
      return new ColorConfigOption(this);
    }
  }
}
