package me.roundaround.trove.client.gui.widget.color;

import me.roundaround.trove.client.gui.util.GuiUtil;
import me.roundaround.trove.client.gui.util.IntRect;
import me.roundaround.trove.client.gui.widget.GridWidget;
import me.roundaround.trove.util.Color;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.function.Consumer;

/** The preset swatch row(s): one clickable color square per preset. */
class SwatchGridWidget extends GridWidget {
  private static final int SWATCH_SIZE = 10;
  private static final int SPACING = 2;
  private static final int MAX_COLUMNS = 8;

  SwatchGridWidget(List<Color> presets, Component message, Consumer<Color> onPick) {
    super(
        widthFor(Math.min(Math.max(presets.size(), 1), MAX_COLUMNS)),
        heightFor(presets.size()),
        SWATCH_SIZE,
        SWATCH_SIZE);
    this.spacing(SPACING);

    for (Color preset : presets) {
      this.add(new SwatchWidget(preset, message, onPick));
    }
  }

  private static int widthFor(int columns) {
    return columns * SWATCH_SIZE + (columns - 1) * SPACING;
  }

  private static int heightFor(int count) {
    int rows = Math.max(1, (count + MAX_COLUMNS - 1) / MAX_COLUMNS);
    return rows * SWATCH_SIZE + (rows - 1) * SPACING;
  }

  private static class SwatchWidget extends AbstractWidget {
    private final Color color;
    private final Consumer<Color> onPick;

    SwatchWidget(Color color, Component message, Consumer<Color> onPick) {
      super(0, 0, SWATCH_SIZE, SWATCH_SIZE, message);
      this.color = color;
      this.onPick = onPick;
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
      IntRect bounds = IntRect.byDimensions(this.getX(), this.getY(), this.getWidth(), this.getHeight());
      GuiUtil.fill(context, bounds, this.color.withAlpha(0xFF).argb());
      GuiUtil.drawStrokedRectangle(
          context, bounds,
          this.isHoveredOrFocused() ? GuiUtil.LABEL_COLOR : GuiUtil.genColorInt(0, 0, 0),
          true);
    }

    @Override
    public void onClick(MouseButtonEvent click, boolean doubled) {
      GuiUtil.playClickSound();
      this.onPick.accept(this.color);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput builder) {
      builder.add(NarratedElementType.TITLE, Component.empty()
          .append(this.getMessage())
          .append(", " + this.color.toHex()));
    }
  }
}
