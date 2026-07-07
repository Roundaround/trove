package me.roundaround.trove.client.gui.widget.color;

import me.roundaround.trove.client.gui.util.GuiUtil;
import me.roundaround.trove.client.gui.util.IntRect;
import me.roundaround.trove.client.gui.widget.drawable.DrawableWidget;
import me.roundaround.trove.util.Color;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/** Old-vs-pending preview: the original color on the left, the edit on the right. */
class PreviewSwatchWidget extends DrawableWidget {
  private static final int CHECKER_LIGHT = 0xFFCCCCCC;
  private static final int CHECKER_DARK = 0xFF808080;

  private final Color original;

  private Color pending;

  PreviewSwatchWidget(int width, int height, Color original, Component message) {
    super(0, 0, width, height, message);
    this.original = original;
    this.pending = original;
  }

  void setPending(Color pending) {
    this.pending = pending;
  }

  @Override
  protected void extractWidgetRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
    IntRect bounds = IntRect.byDimensions(this.getX(), this.getY(), this.getWidth(), this.getHeight());
    this.drawCheckerboard(context, bounds);

    int middle = bounds.left() + bounds.getWidth() / 2;
    context.fill(bounds.left(), bounds.top(), middle, bounds.bottom(), this.original.argb());
    context.fill(middle, bounds.top(), bounds.right(), bounds.bottom(), this.pending.argb());
    GuiUtil.drawStrokedRectangle(context, bounds, GuiUtil.genColorInt(0, 0, 0), true);
  }

  private void drawCheckerboard(GuiGraphicsExtractor context, IntRect bounds) {
    int cell = Math.max(2, bounds.getHeight() / 2);
    for (int row = 0; row * cell < bounds.getHeight(); row++) {
      for (int col = 0; col * cell < bounds.getWidth(); col++) {
        int left = bounds.left() + col * cell;
        int top = bounds.top() + row * cell;
        int right = Math.min(left + cell, bounds.right());
        int bottom = Math.min(top + cell, bounds.bottom());
        context.fill(left, top, right, bottom, (row + col) % 2 == 0 ? CHECKER_LIGHT : CHECKER_DARK);
      }
    }
  }
}
