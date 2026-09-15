package me.roundaround.trove.client.gui.widget.color;

import com.mojang.blaze3d.platform.InputConstants;
import me.roundaround.trove.client.gui.util.GuiUtil;
import me.roundaround.trove.client.gui.util.IntRect;
import me.roundaround.trove.util.Color;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/**
 * The saturation/value plane for the current hue: a horizontal white-to-hue
 * gradient overlaid with a vertical transparent-to-black gradient. Saturation
 * runs left to right, value bottom to top.
 */
class SvSquareWidget extends AbstractWidget {
  private static final float STEP_FINE = 0.01f;
  private static final float STEP_COARSE = 0.1f;

  private final SvChangeListener listener;

  private float hue;
  private float saturation;
  private float value;

  SvSquareWidget(int size, float hue, float saturation, float value, Component message, SvChangeListener listener) {
    super(0, 0, size, size, message);
    this.hue = hue;
    this.saturation = saturation;
    this.value = value;
    this.listener = listener;
  }

  void setHue(float hue) {
    this.hue = hue;
  }

  void setSaturationAndValue(float saturation, float value) {
    this.saturation = saturation;
    this.value = value;
  }

  @Override
  protected void extractWidgetRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
    IntRect bounds = IntRect.byDimensions(this.getX(), this.getY(), this.getWidth(), this.getHeight());

    GuiUtil.fillHorizontalGradient(
        context, bounds, GuiUtil.genColorInt(1f, 1f, 1f), Color.fromHsv(this.hue, 1f, 1f).argb());
    GuiUtil.fillVerticalGradient(
        context, bounds, GuiUtil.genColorInt(0f, 0f, 0f, 0f), GuiUtil.genColorInt(0f, 0f, 0f, 1f));
    GuiUtil.drawStrokedRectangle(context, bounds, GuiUtil.genColorInt(0, 0, 0), true);

    int cursorX = this.getX() + Math.round(this.saturation * (this.getWidth() - 1));
    int cursorY = this.getY() + Math.round((1f - this.value) * (this.getHeight() - 1));
    IntRect cursor = IntRect.byDimensions(cursorX - 2, cursorY - 2, 5, 5);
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
    switch (input.input()) {
      case InputConstants.KEY_LEFT -> this.apply(this.saturation - step, this.value);
      case InputConstants.KEY_RIGHT -> this.apply(this.saturation + step, this.value);
      case InputConstants.KEY_UP -> this.apply(this.saturation, this.value + step);
      case InputConstants.KEY_DOWN -> this.apply(this.saturation, this.value - step);
      default -> {
        return super.keyPressed(input);
      }
    }
    return true;
  }

  @Override
  protected void updateWidgetNarration(NarrationElementOutput builder) {
    builder.add(NarratedElementType.TITLE, Component.empty()
        .append(this.getMessage())
        .append(", %d%%, %d%%".formatted(Math.round(this.saturation * 100), Math.round(this.value * 100))));
  }

  private void setFromMouse(double mouseX, double mouseY) {
    this.apply(
        (float) ((mouseX - this.getX()) / Math.max(1, this.getWidth() - 1)),
        1f - (float) ((mouseY - this.getY()) / Math.max(1, this.getHeight() - 1)));
  }

  private void apply(float saturation, float value) {
    this.saturation = Mth.clamp(saturation, 0f, 1f);
    this.value = Mth.clamp(value, 0f, 1f);
    this.listener.onSvChanged(this.saturation, this.value);
  }

  @FunctionalInterface
  interface SvChangeListener {
    void onSvChanged(float saturation, float value);
  }
}
