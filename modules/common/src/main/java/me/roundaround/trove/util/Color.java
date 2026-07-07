package me.roundaround.trove.util;

/**
 * An immutable color backed by a packed ARGB int. The shared value type for
 * every color-shaped API in the stack: the config option (trove-config)
 * serializes it as hex text, the picker widget (trove-gui) edits it via HSV —
 * this record owns the parse/format/HSV math both sides need.
 *
 * <p>Hex is the only text form: {@code #RRGGBB} when fully opaque, else
 * {@code #AARRGGBB}; parsed case-insensitively, emitted uppercase.
 * Hue is degrees {@code [0, 360)}; saturation/value are {@code [0, 1]}.
 */
public record Color(int argb) {
  /** Fully-opaque color from a packed {@code 0xRRGGBB} int; any alpha bits are overwritten. */
  public static Color ofRgb(int rgb) {
    return new Color(0xFF000000 | (rgb & 0x00FFFFFF));
  }

  public static Color of(int alpha, int red, int green, int blue) {
    return new Color(
        (clampChannel(alpha) << 24)
            | (clampChannel(red) << 16)
            | (clampChannel(green) << 8)
            | clampChannel(blue));
  }

  /** Fully-opaque color from HSV; hue in degrees (wrapped), saturation/value clamped to [0, 1]. */
  public static Color fromHsv(float hue, float saturation, float value) {
    return fromHsv(hue, saturation, value, 0xFF);
  }

  public static Color fromHsv(float hue, float saturation, float value, int alpha) {
    float h = wrapHue(hue);
    float s = clampUnit(saturation);
    float v = clampUnit(value);

    float chroma = v * s;
    float x = chroma * (1f - Math.abs((h / 60f) % 2f - 1f));
    float m = v - chroma;

    float r;
    float g;
    float b;
    switch ((int) (h / 60f)) {
      case 0 -> {
        r = chroma;
        g = x;
        b = 0f;
      }
      case 1 -> {
        r = x;
        g = chroma;
        b = 0f;
      }
      case 2 -> {
        r = 0f;
        g = chroma;
        b = x;
      }
      case 3 -> {
        r = 0f;
        g = x;
        b = chroma;
      }
      case 4 -> {
        r = x;
        g = 0f;
        b = chroma;
      }
      default -> {
        r = chroma;
        g = 0f;
        b = x;
      }
    }

    return of(alpha, Math.round((r + m) * 255f), Math.round((g + m) * 255f), Math.round((b + m) * 255f));
  }

  /**
   * Parse {@code #RRGGBB} / {@code #AARRGGBB} (case-insensitive, surrounding
   * whitespace ignored). Returns {@code null} for anything else.
   */
  public static Color parse(String text) {
    if (text == null) {
      return null;
    }
    String hex = text.strip();
    if (hex.length() != 7 && hex.length() != 9) {
      return null;
    }
    if (hex.charAt(0) != '#') {
      return null;
    }
    long value;
    try {
      value = Long.parseLong(hex.substring(1), 16);
    } catch (NumberFormatException e) {
      return null;
    }
    if (hex.length() == 7) {
      return ofRgb((int) value);
    }
    return new Color((int) value);
  }

  /** {@code #RRGGBB} when fully opaque, else {@code #AARRGGBB}; uppercase. */
  public String toHex() {
    if (this.alpha() == 0xFF) {
      return String.format("#%06X", this.rgb());
    }
    return String.format("#%08X", this.argb);
  }

  public int rgb() {
    return this.argb & 0x00FFFFFF;
  }

  public int alpha() {
    return (this.argb >>> 24) & 0xFF;
  }

  public int red() {
    return (this.argb >>> 16) & 0xFF;
  }

  public int green() {
    return (this.argb >>> 8) & 0xFF;
  }

  public int blue() {
    return this.argb & 0xFF;
  }

  /** {@code [hue, saturation, value]}; hue is 0 for grays (saturation 0). */
  public float[] toHsv() {
    float r = this.red() / 255f;
    float g = this.green() / 255f;
    float b = this.blue() / 255f;

    float max = Math.max(r, Math.max(g, b));
    float min = Math.min(r, Math.min(g, b));
    float delta = max - min;

    float hue;
    if (delta == 0f) {
      hue = 0f;
    } else if (max == r) {
      hue = 60f * (((g - b) / delta) % 6f);
    } else if (max == g) {
      hue = 60f * ((b - r) / delta + 2f);
    } else {
      hue = 60f * ((r - g) / delta + 4f);
    }

    return new float[] {wrapHue(hue), max == 0f ? 0f : delta / max, max};
  }

  public Color withAlpha(int alpha) {
    return new Color((clampChannel(alpha) << 24) | this.rgb());
  }

  public Color withHue(float hue) {
    float[] hsv = this.toHsv();
    return fromHsv(hue, hsv[1], hsv[2], this.alpha());
  }

  public Color withSaturation(float saturation) {
    float[] hsv = this.toHsv();
    return fromHsv(hsv[0], saturation, hsv[2], this.alpha());
  }

  public Color withValue(float value) {
    float[] hsv = this.toHsv();
    return fromHsv(hsv[0], hsv[1], value, this.alpha());
  }

  @Override
  public String toString() {
    return this.toHex();
  }

  private static int clampChannel(int channel) {
    return Math.min(255, Math.max(0, channel));
  }

  private static float clampUnit(float value) {
    return Math.min(1f, Math.max(0f, value));
  }

  private static float wrapHue(float hue) {
    return ((hue % 360f) + 360f) % 360f;
  }
}
