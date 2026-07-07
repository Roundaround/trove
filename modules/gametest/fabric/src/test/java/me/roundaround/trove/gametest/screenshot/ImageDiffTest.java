package me.roundaround.trove.gametest.screenshot;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ImageDiffTest {
  private static int[] filled(int size, int pixel) {
    int[] pixels = new int[size];
    java.util.Arrays.fill(pixels, pixel);
    return pixels;
  }

  @Test
  void identicalImagesPass() {
    int[] pixels = filled(16, 0xFF336699);
    ImageDiff.Result result = ImageDiff.compare(pixels, 4, 4, pixels.clone(), 4, 4, 0, 0.0, true);

    assertTrue(result.passed());
    assertEquals(16, result.totalCompared());
    assertEquals(0, result.mismatches());
  }

  @Test
  void dimensionMismatchFailsImmediately() {
    ImageDiff.Result result = ImageDiff.compare(
        filled(16, 0xFF000000), 4, 4, filled(20, 0xFF000000), 5, 4, 255, 100.0, true);

    assertTrue(result.dimensionMismatch());
    assertFalse(result.passed());
  }

  @Test
  void channelToleranceAbsorbsSmallDrift() {
    int[] expected = filled(16, 0xFF808080);
    int[] driftedWithin = filled(16, 0xFF888878);   // +8/-8 per channel
    int[] driftedBeyond = filled(16, 0xFF8A8080);   // +10 on one channel

    assertTrue(ImageDiff.compare(expected, 4, 4, driftedWithin, 4, 4, 8, 0.0, true).passed());

    ImageDiff.Result beyond = ImageDiff.compare(expected, 4, 4, driftedBeyond, 4, 4, 8, 0.0, true);
    assertFalse(beyond.passed());
    assertEquals(16, beyond.mismatches());
  }

  @Test
  void maxDiffPercentAllowsBoundedMismatches() {
    int[] expected = filled(100, 0xFF000000);
    int[] actual = expected.clone();
    actual[0] = 0xFFFFFFFF; // 1 of 100 pixels = 1%

    assertTrue(ImageDiff.compare(expected, 10, 10, actual, 10, 10, 0, 1.0, true).passed());
    assertFalse(ImageDiff.compare(expected, 10, 10, actual, 10, 10, 0, 0.5, true).passed());
  }

  @Test
  void alphaIgnoredByDefaultButComparableOnRequest() {
    int[] expected = filled(4, 0xFF123456);
    int[] translucent = filled(4, 0x80123456);

    assertTrue(ImageDiff.compare(expected, 2, 2, translucent, 2, 2, 0, 0.0, true).passed());
    assertFalse(ImageDiff.compare(expected, 2, 2, translucent, 2, 2, 0, 0.0, false).passed());
  }

  @Test
  void diffImageMarksMismatchesMagentaAndDimsMatches() {
    int[] expected = {0xFFFFFFFF, 0xFF000000};
    int[] actual = {0xFFFFFFFF, 0xFFFF0000};

    int[] diff = ImageDiff.diffImage(expected, actual, 2, 1, 0, true);

    assertEquals(0xFF7F7F7F, diff[0], "matching white dims to half-gray");
    assertEquals(0xFFFF00FF, diff[1], "mismatch is magenta");
  }

  @Test
  void cropCopiesTheSubRectangle() {
    // 4x2: row0 = 0..3, row1 = 4..7
    int[] pixels = {0, 1, 2, 3, 4, 5, 6, 7};

    ImageDiff.Cropped cropped = ImageDiff.crop(pixels, 4, 2, new Region.PixelRect(1, 0, 2, 2));

    assertEquals(2, cropped.width());
    assertEquals(2, cropped.height());
    assertArrayEquals(new int[] {1, 2, 5, 6}, cropped.pixels());
  }

  @Test
  void cropClampsToImageBounds() {
    int[] pixels = {0, 1, 2, 3};

    ImageDiff.Cropped cropped = ImageDiff.crop(pixels, 2, 2, new Region.PixelRect(1, 1, 5, 5));

    assertEquals(1, cropped.width());
    assertEquals(1, cropped.height());
    assertArrayEquals(new int[] {3}, cropped.pixels());
  }

  @Test
  void redactFillsOpaqueBlackInPlace() {
    int[] pixels = filled(16, 0xFFFFFFFF);

    ImageDiff.redact(pixels, 4, 4, new Region.PixelRect(1, 1, 2, 2));

    assertEquals(0xFFFFFFFF, pixels[0]);
    assertEquals(0xFF000000, pixels[5]);
    assertEquals(0xFF000000, pixels[6]);
    assertEquals(0xFF000000, pixels[9]);
    assertEquals(0xFF000000, pixels[10]);
    assertEquals(0xFFFFFFFF, pixels[15]);
  }

  @Test
  void redactedRegionsCanNeverMismatch() {
    int[] expected = filled(16, 0xFF111111);
    int[] actual = filled(16, 0xFF999999);
    Region.PixelRect all = new Region.PixelRect(0, 0, 4, 4);

    ImageDiff.redact(expected, 4, 4, all);
    ImageDiff.redact(actual, 4, 4, all);

    assertTrue(ImageDiff.compare(expected, 4, 4, actual, 4, 4, 0, 0.0, true).passed());
  }

  @Test
  void guiRegionScalesToFramebufferPixels() {
    Region.PixelRect rect = Region.gui(10, 20, 30, 40).scaled(2);

    assertEquals(20, rect.x());
    assertEquals(40, rect.y());
    assertEquals(60, rect.width());
    assertEquals(80, rect.height());
  }

  @Test
  void specNameValidation() {
    assertEquals("config-screen", ScreenshotSpec.named("config-screen").name());
    org.junit.jupiter.api.Assertions.assertThrows(
        IllegalArgumentException.class, () -> ScreenshotSpec.named("bad name/with:stuff"));
  }

  @Test
  void specDefaultsAndOverrides() {
    ScreenshotSpec defaults = ScreenshotSpec.named("shot");
    assertEquals(8, defaults.channelToleranceOr(8));
    assertEquals(0.05, defaults.maxDiffPercentOr(0.05));
    assertTrue(defaults.isIgnoreAlpha());
    assertFalse(defaults.isWaitForStableFrame());
    assertFalse(defaults.isPerLoader());

    ScreenshotSpec custom = ScreenshotSpec.named("shot")
        .channelTolerance(12)
        .maxDiffPercent(0.5)
        .ignoreAlpha(false)
        .waitForStableFrame()
        .perLoader();
    assertEquals(12, custom.channelToleranceOr(8));
    assertEquals(0.5, custom.maxDiffPercentOr(0.05));
    assertFalse(custom.isIgnoreAlpha());
    assertTrue(custom.isWaitForStableFrame());
    assertTrue(custom.isPerLoader());
  }
}
