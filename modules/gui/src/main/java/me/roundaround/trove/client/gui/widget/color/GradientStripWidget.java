package me.roundaround.trove.client.gui.widget.color;

import com.mojang.blaze3d.platform.InputConstants;
import me.roundaround.trove.client.gui.util.GuiUtil;
import me.roundaround.trove.client.gui.util.IntRect;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.util.function.Supplier;

/**
 * A click-and-drag gradient slider over a 0..1 fraction. Reused for the hue
 * strip (vertical, the six-segment rainbow) and the alpha strip (horizontal,
 * checkerboard under a transparent-to-opaque run of the current color). Stops
 * are re-read every frame so a strip whose gradient depends on live picker
 * state stays current without explicit invalidation.
 */
class GradientStripWidget extends AbstractWidget {
  private static final float STEP_FINE = 0.01f;
  private static final float STEP_COARSE = 0.1f;
  private static final int CHECKER_LIGHT = 0xFFCCCCCC;
  private static final int CHECKER_DARK = 0xFF808080;

  private final boolean vertical;
  private final Supplier<int[]> stops;
  private final boolean checkerboard;
  private final FractionChangeListener listener;

  private float fraction;

  GradientStripWidget(
      int width,
      int height,
      boolean vertical,
      Supplier<int[]> stops,
      boolean checkerboard,
      float fraction,
      Component message,
      FractionChangeListener listener
  ) {
    super(0, 0, width, height, message);
    this.vertical = vertical;
    this.stops = stops;
    this.checkerboard = checkerboard;
    this.fraction = Mth.clamp(fraction, 0f, 1f);
    this.listener = listener;
  }

  void setFraction(float fraction) {
    this.fraction = Mth.clamp(fraction, 0f, 1f);
  }

  @Override
  protected void extractWidgetRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
    IntRect bounds = IntRect.byDimensions(this.getX(), this.getY(), this.getWidth(), this.getHeight());

    if (this.checkerboard) {
      this.drawCheckerboard(context, bounds);
    }

    int[] colors = this.stops.get();
    int length = this.vertical ? this.getHeight() : this.getWidth();
    for (int i = 0; i < colors.length - 1; i++) {
      int from = Math.round(i * (float) length / (colors.length - 1));
      int to = Math.round((i + 1) * (float) length / (colors.length - 1));
      if (this.vertical) {
        GuiUtil.fillVerticalGradient(
            context, bounds.left(), bounds.top() + from, bounds.right(), bounds.top() + to,
            colors[i], colors[i + 1]);
      } else {
        GuiUtil.fillHorizontalGradient(
            context, bounds.left() + from, bounds.top(), bounds.left() + to, bounds.bottom(),
            colors[i], colors[i + 1]);
      }
    }

    GuiUtil.drawStrokedRectangle(context, bounds, GuiUtil.genColorInt(0, 0, 0), true);

    IntRect cursor;
    if (this.vertical) {
      int cursorY = this.getY() + Math.round(this.fraction * (this.getHeight() - 1));
      cursor = IntRect.byDimensions(this.getX() - 1, cursorY - 1, this.getWidth() + 2, 3);
    } else {
      int cursorX = this.getX() + Math.round(this.fraction * (this.getWidth() - 1));
      cursor = IntRect.byDimensions(cursorX - 1, this.getY() - 1, 3, this.getHeight() + 2);
    }
    GuiUtil.drawStrokedRectangle(context, cursor, GuiUtil.genColorInt(0, 0, 0), true);
    GuiUtil.drawStrokedRectangle(context, cursor, GuiUtil.LABEL_COLOR);
  }

  @Override
  public void onClick(MouseButtonEvent click, boolean doubled) {
    this.setFromMouse(click.x(), click.y());
  }

  @Override
  protected void onDrag(MouseButtonEvent click, double deltaX, double deltaY) {
    this.setFromMouse(click.x(), click.y());
  }

  @Override
  public boolean keyPressed(KeyEvent input) {
    float step = input.hasShiftDown() ? STEP_COARSE : STEP_FINE;
    int towardZero = this.vertical ? InputConstants.KEY_UP : InputConstants.KEY_LEFT;
    int towardOne = this.vertical ? InputConstants.KEY_DOWN : InputConstants.KEY_RIGHT;

    if (input.input() == towardZero) {
      this.apply(this.fraction - step);
      return true;
    }
    if (input.input() == towardOne) {
      this.apply(this.fraction + step);
      return true;
    }
    return super.keyPressed(input);
  }

  @Override
  protected void updateWidgetNarration(NarrationElementOutput builder) {
    builder.add(NarratedElementType.TITLE, Component.empty()
        .append(this.getMessage())
        .append(", %d%%".formatted(Math.round(this.fraction * 100))));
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

  private void setFromMouse(double mouseX, double mouseY) {
    if (this.vertical) {
      this.apply((float) ((mouseY - this.getY()) / Math.max(1, this.getHeight() - 1)));
    } else {
      this.apply((float) ((mouseX - this.getX()) / Math.max(1, this.getWidth() - 1)));
    }
  }

  private void apply(float fraction) {
    this.fraction = Mth.clamp(fraction, 0f, 1f);
    this.listener.onFractionChanged(this.fraction);
  }

  @FunctionalInterface
  interface FractionChangeListener {
    void onFractionChanged(float fraction);
  }
}
