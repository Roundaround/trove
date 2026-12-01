package me.roundaround.trove.gametest.screenshot;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

class ImageScaleTest {
  @Test
  void leavesImagesThatFitUntouched() {
    int[] pixels = {1, 2, 3, 4};
    ImageDiff.Cropped result = ImageScale.fitWidth(pixels, 2, 2, 4);

    assertSame(pixels, result.pixels());
    assertEquals(2, result.width());
  }

  @Test
  void averagesEachBlockAndKeepsAspect() {
    int[] pixels = {
        0xFF000000, 0xFF0000FF, 0xFFFFFFFF, 0xFFFFFFFF,
        0xFF00FF00, 0xFFFF0000, 0xFFFFFFFF, 0xFFFFFFFF};
    ImageDiff.Cropped result = ImageScale.fitWidth(pixels, 4, 2, 2);

    assertEquals(2, result.width());
    assertEquals(1, result.height());
    assertArrayEquals(new int[] {0xFF3F3F3F, 0xFFFFFFFF}, result.pixels());
  }
}
