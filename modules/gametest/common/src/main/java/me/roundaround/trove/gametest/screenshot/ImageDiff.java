package me.roundaround.trove.gametest.screenshot;

/**
 * Pure pixel-compare engine for golden screenshots. Operates on packed 32-bit
 * pixel arrays (alpha in bits 24-31 — true for both ARGB and ABGR packing, so
 * the math is agnostic to NativeImage's channel order as long as both sides
 * came through the same API). No LWJGL/Minecraft types: plain-JUnit testable.
 */
public final class ImageDiff {
  private static final int MAGENTA = 0xFFFF00FF;

  private ImageDiff() {
  }

  /** The outcome of one golden compare. {@code percent} is mismatches as a percentage of compared pixels. */
  public record Result(int totalCompared, int mismatches, double percent, boolean dimensionMismatch,
                       boolean passed) {
  }

  /**
   * Compare {@code actual} against {@code expected}. A dimension mismatch is an
   * immediate fail (a resolution/config error, not a pixel diff); otherwise a
   * pixel mismatches when any compared channel differs by more than
   * {@code channelTolerance}, and the image fails when the mismatch percentage
   * exceeds {@code maxDiffPercent}.
   */
  public static Result compare(
      int[] expected, int expectedWidth, int expectedHeight,
      int[] actual, int actualWidth, int actualHeight,
      int channelTolerance, double maxDiffPercent, boolean ignoreAlpha
  ) {
    if (expectedWidth != actualWidth || expectedHeight != actualHeight) {
      return new Result(0, 0, 100.0, true, false);
    }

    int total = expectedWidth * expectedHeight;
    int mismatches = 0;
    for (int i = 0; i < total; i++) {
      if (!pixelMatches(expected[i], actual[i], channelTolerance, ignoreAlpha)) {
        mismatches++;
      }
    }

    double percent = total == 0 ? 0.0 : (mismatches * 100.0) / total;
    return new Result(total, mismatches, percent, false, percent <= maxDiffPercent);
  }

  /** The reviewable heatmap: grayscale-dimmed actual with mismatched pixels in magenta. */
  public static int[] diffImage(
      int[] expected, int[] actual, int width, int height, int channelTolerance, boolean ignoreAlpha
  ) {
    int[] diff = new int[width * height];
    for (int i = 0; i < diff.length; i++) {
      if (!pixelMatches(expected[i], actual[i], channelTolerance, ignoreAlpha)) {
        diff[i] = MAGENTA;
      } else {
        int gray = (channel(actual[i], 0) + channel(actual[i], 8) + channel(actual[i], 16)) / 3 / 2;
        diff[i] = 0xFF000000 | (gray << 16) | (gray << 8) | gray;
      }
    }
    return diff;
  }

  /** Copy out a sub-rectangle (clamped to the image bounds). */
  public static Cropped crop(int[] pixels, int width, int height, Region.PixelRect rect) {
    int left = Math.max(0, rect.x());
    int top = Math.max(0, rect.y());
    int right = Math.min(width, rect.x() + rect.width());
    int bottom = Math.min(height, rect.y() + rect.height());
    int cropWidth = Math.max(0, right - left);
    int cropHeight = Math.max(0, bottom - top);

    int[] cropped = new int[cropWidth * cropHeight];
    for (int row = 0; row < cropHeight; row++) {
      System.arraycopy(pixels, (top + row) * width + left, cropped, row * cropWidth, cropWidth);
    }
    return new Cropped(cropped, cropWidth, cropHeight);
  }

  /** Fill a rectangle (clamped) with opaque black, in place. */
  public static void redact(int[] pixels, int width, int height, Region.PixelRect rect) {
    int left = Math.max(0, rect.x());
    int top = Math.max(0, rect.y());
    int right = Math.min(width, rect.x() + rect.width());
    int bottom = Math.min(height, rect.y() + rect.height());

    for (int row = top; row < bottom; row++) {
      for (int col = left; col < right; col++) {
        pixels[row * width + col] = 0xFF000000;
      }
    }
  }

  static boolean pixelMatches(int a, int b, int channelTolerance, boolean ignoreAlpha) {
    if (Math.abs(channel(a, 0) - channel(b, 0)) > channelTolerance
        || Math.abs(channel(a, 8) - channel(b, 8)) > channelTolerance
        || Math.abs(channel(a, 16) - channel(b, 16)) > channelTolerance) {
      return false;
    }
    return ignoreAlpha || Math.abs(channel(a, 24) - channel(b, 24)) <= channelTolerance;
  }

  private static int channel(int pixel, int shift) {
    return (pixel >>> shift) & 0xFF;
  }

  public record Cropped(int[] pixels, int width, int height) {
  }
}
