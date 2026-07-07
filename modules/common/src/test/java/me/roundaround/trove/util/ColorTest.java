package me.roundaround.trove.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ColorTest {
  @Test
  void parseRgbHexRoundTrips() {
    Color color = Color.parse("#1A2B3C");
    assertEquals(0xFF1A2B3C, color.argb());
    assertEquals("#1A2B3C", color.toHex());
  }

  @Test
  void parseArgbHexRoundTrips() {
    Color color = Color.parse("#801A2B3C");
    assertEquals(0x801A2B3C, color.argb());
    assertEquals("#801A2B3C", color.toHex());
  }

  @Test
  void parseIsCaseInsensitiveAndTrims() {
    assertEquals(0xFFABCDEF, Color.parse("#abcdef").argb());
    assertEquals(0xFFABCDEF, Color.parse("  #AbCdEf  ").argb());
  }

  @Test
  void parseRejectsMalformedText() {
    assertNull(Color.parse(null));
    assertNull(Color.parse(""));
    assertNull(Color.parse("red"));
    assertNull(Color.parse("1A2B3C"));
    assertNull(Color.parse("#1A2B"));
    assertNull(Color.parse("#GGGGGG"));
    assertNull(Color.parse("#1A2B3C4D5E"));
  }

  @Test
  void opaqueEmitsSixDigitsTranslucentEmitsEight() {
    assertEquals("#FF0000", Color.of(255, 255, 0, 0).toHex());
    assertEquals("#80FF0000", Color.of(128, 255, 0, 0).toHex());
    assertEquals("#00FF0000", Color.of(0, 255, 0, 0).toHex());
  }

  @Test
  void ofRgbForcesOpaqueAlpha() {
    assertEquals(0xFF123456, Color.ofRgb(0x123456).argb());
    assertEquals(0xFF123456, Color.ofRgb(0xAB123456).argb(), "alpha bits in the input are overwritten");
  }

  @Test
  void channelAccessors() {
    Color color = new Color(0x80102030);
    assertEquals(0x80, color.alpha());
    assertEquals(0x10, color.red());
    assertEquals(0x20, color.green());
    assertEquals(0x30, color.blue());
    assertEquals(0x102030, color.rgb());
  }

  @Test
  void hsvPrimariesConvertExactly() {
    assertEquals(0xFFFF0000, Color.fromHsv(0f, 1f, 1f).argb());
    assertEquals(0xFF00FF00, Color.fromHsv(120f, 1f, 1f).argb());
    assertEquals(0xFF0000FF, Color.fromHsv(240f, 1f, 1f).argb());
    assertEquals(0xFFFFFFFF, Color.fromHsv(0f, 0f, 1f).argb());
    assertEquals(0xFF000000, Color.fromHsv(0f, 1f, 0f).argb());
  }

  @Test
  void hsvRoundTripsThroughRgb() {
    for (float hue = 0f; hue < 360f; hue += 30f) {
      Color color = Color.fromHsv(hue, 0.5f, 0.75f);
      float[] hsv = color.toHsv();
      assertEquals(hue, hsv[0], 1.5f, "hue should survive the 8-bit round trip");
      assertEquals(0.5f, hsv[1], 0.01f);
      assertEquals(0.75f, hsv[2], 0.01f);
    }
  }

  @Test
  void hsvDegeneratePoints() {
    // Saturation 0 (gray): hue collapses to 0, value preserved.
    float[] gray = Color.of(255, 128, 128, 128).toHsv();
    assertEquals(0f, gray[0]);
    assertEquals(0f, gray[1]);
    assertEquals(128f / 255f, gray[2], 0.001f);

    // Value 0 (black): everything but value is 0.
    float[] black = new Color(0xFF000000).toHsv();
    assertEquals(0f, black[0]);
    assertEquals(0f, black[1]);
    assertEquals(0f, black[2]);
  }

  @Test
  void hueWrapsAround() {
    assertEquals(Color.fromHsv(0f, 1f, 1f), Color.fromHsv(360f, 1f, 1f));
    assertEquals(Color.fromHsv(350f, 1f, 1f), Color.fromHsv(-10f, 1f, 1f));
  }

  @Test
  void withersPreserveTheOtherComponents() {
    Color color = Color.fromHsv(200f, 0.6f, 0.8f, 128);

    assertEquals(64, color.withAlpha(64).alpha());
    assertEquals(color.rgb(), color.withAlpha(64).rgb());

    Color rehued = color.withHue(100f);
    assertEquals(100f, rehued.toHsv()[0], 1.5f);
    assertEquals(0.6f, rehued.toHsv()[1], 0.01f);
    assertEquals(128, rehued.alpha());

    Color resaturated = color.withSaturation(0.2f);
    assertEquals(200f, resaturated.toHsv()[0], 1.5f);
    assertEquals(0.2f, resaturated.toHsv()[1], 0.01f);

    Color revalued = color.withValue(0.3f);
    assertEquals(0.3f, revalued.toHsv()[2], 0.01f);
  }

  @Test
  void ofClampsChannels() {
    assertEquals(0xFFFF0000, Color.of(300, 300, -5, 0).argb());
  }

  @Test
  void toStringIsTheHexForm() {
    assertEquals("#123456", Color.ofRgb(0x123456).toString());
  }
}
