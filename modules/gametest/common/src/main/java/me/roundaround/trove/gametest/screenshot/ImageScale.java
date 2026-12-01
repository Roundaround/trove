package me.roundaround.trove.gametest.screenshot;

/** Area-averaging downscale for in-memory ARGB captures; keeps image tokens bounded without aliasing text. */
public final class ImageScale {
  private ImageScale() {
  }

  /** Scale down to at most {@code maxWidth} wide, keeping the aspect ratio; returns the input when it already fits. */
  public static ImageDiff.Cropped fitWidth(int[] argb, int width, int height, int maxWidth) {
    if (maxWidth <= 0 || width <= maxWidth) {
      return new ImageDiff.Cropped(argb, width, height);
    }
    int targetWidth = maxWidth;
    int targetHeight = Math.max(1, (int) Math.round(height * (double) maxWidth / width));
    int[] out = new int[targetWidth * targetHeight];
    for (int ty = 0; ty < targetHeight; ty++) {
      int y0 = (int) ((long) ty * height / targetHeight);
      int y1 = Math.max(y0 + 1, (int) ((long) (ty + 1) * height / targetHeight));
      for (int tx = 0; tx < targetWidth; tx++) {
        int x0 = (int) ((long) tx * width / targetWidth);
        int x1 = Math.max(x0 + 1, (int) ((long) (tx + 1) * width / targetWidth));
        long a = 0;
        long r = 0;
        long g = 0;
        long b = 0;
        int count = 0;
        for (int y = y0; y < y1; y++) {
          int row = y * width;
          for (int x = x0; x < x1; x++) {
            int pixel = argb[row + x];
            a += pixel >>> 24;
            r += (pixel >>> 16) & 0xFF;
            g += (pixel >>> 8) & 0xFF;
            b += pixel & 0xFF;
            count++;
          }
        }
        out[ty * targetWidth + tx] = (int) (a / count) << 24
            | (int) (r / count) << 16
            | (int) (g / count) << 8
            | (int) (b / count);
      }
    }
    return new ImageDiff.Cropped(out, targetWidth, targetHeight);
  }
}
