package me.roundaround.trove.client.gui.widget.color;

import me.roundaround.trove.client.gui.layout.linear.LinearLayoutWidget;
import me.roundaround.trove.client.gui.util.Axis;
import me.roundaround.trove.client.gui.util.GuiUtil;
import me.roundaround.trove.util.Color;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.function.Consumer;

/**
 * HSV color picker composite: saturation/value plane + hue strip, an optional
 * alpha strip, an old-vs-pending preview, and a preset swatch grid.
 *
 * <p>The source of truth is HSV floats + alpha with ARGB derived — never the
 * reverse — so a fully desaturated or black color keeps its hue and the
 * cursors don't snap to red. {@link #setColor} recomputes HSV only when the
 * incoming ARGB differs from the derived one, and never fires
 * {@code onChange} (that callback reports user edits only).
 */
public class ColorPickerWidget extends LinearLayoutWidget {
  private static final int SV_SIZE = 80;
  private static final int STRIP_THICKNESS = 10;
  private static final int PREVIEW_HEIGHT = 14;

  private final SvSquareWidget svSquare;
  private final GradientStripWidget hueStrip;
  private final GradientStripWidget alphaStrip;
  private final PreviewSwatchWidget preview;
  private final Consumer<Color> onChange;

  private float hue;
  private float saturation;
  private float value;
  private int alpha;
  private Color color;

  private ColorPickerWidget(Builder builder) {
    super(Axis.VERTICAL);
    this.spacing(GuiUtil.PADDING);
    this.onChange = builder.onChange;

    this.color = builder.allowAlpha ? builder.initialColor : builder.initialColor.withAlpha(0xFF);
    float[] hsv = this.color.toHsv();
    this.hue = hsv[0];
    this.saturation = hsv[1];
    this.value = hsv[2];
    this.alpha = this.color.alpha();

    String modId = builder.modId;
    int fullWidth = SV_SIZE + GuiUtil.PADDING + STRIP_THICKNESS;

    LinearLayoutWidget topRow = LinearLayoutWidget.horizontal().spacing(GuiUtil.PADDING);
    this.svSquare = topRow.add(new SvSquareWidget(
        SV_SIZE, this.hue, this.saturation, this.value,
        Component.translatable(modId + ".trove.color.sv"),
        this::onSvChanged));
    this.hueStrip = topRow.add(new GradientStripWidget(
        STRIP_THICKNESS, SV_SIZE, true, ColorPickerWidget::hueStops, false, this.hue / 360f,
        Component.translatable(modId + ".trove.color.hue"),
        this::onHueChanged));
    this.add(topRow);

    if (builder.allowAlpha) {
      this.alphaStrip = this.add(new GradientStripWidget(
          fullWidth, STRIP_THICKNESS, false, this::alphaStops, true, this.alpha / 255f,
          Component.translatable(modId + ".trove.color.alpha"),
          this::onAlphaChanged));
    } else {
      this.alphaStrip = null;
    }

    this.preview = this.add(new PreviewSwatchWidget(
        fullWidth, PREVIEW_HEIGHT, this.color,
        Component.translatable(modId + ".trove.color.preview")));

    if (!builder.presets.isEmpty()) {
      this.add(new SwatchGridWidget(
          builder.presets,
          Component.translatable(modId + ".trove.color.preset"),
          this::onSwatchPicked));
    }
  }

  public Color getColor() {
    return this.color;
  }

  public void setColor(Color color) {
    Color incoming = this.alphaStrip == null ? color.withAlpha(0xFF) : color;
    if (incoming.argb() == this.color.argb()) {
      return;
    }

    this.color = incoming;
    float[] hsv = incoming.toHsv();
    // Keep the current hue (and saturation at black) when the incoming color is
    // degenerate — otherwise the cursors snap to red on every gray round trip.
    if (hsv[2] == 0f) {
      hsv[0] = this.hue;
      hsv[1] = this.saturation;
    } else if (hsv[1] == 0f) {
      hsv[0] = this.hue;
    }
    this.hue = hsv[0];
    this.saturation = hsv[1];
    this.value = hsv[2];
    this.alpha = incoming.alpha();

    this.syncLeaves();
  }

  private void onSvChanged(float saturation, float value) {
    this.saturation = saturation;
    this.value = value;
    this.applyEdit();
  }

  private void onHueChanged(float fraction) {
    this.hue = fraction * 360f;
    this.svSquare.setHue(this.hue);
    this.applyEdit();
  }

  private void onAlphaChanged(float fraction) {
    this.alpha = Math.round(fraction * 255f);
    this.applyEdit();
  }

  private void onSwatchPicked(Color picked) {
    Color incoming = this.alphaStrip == null ? picked.withAlpha(0xFF) : picked;
    if (incoming.argb() == this.color.argb()) {
      return;
    }
    this.setColor(incoming);
    if (this.onChange != null) {
      this.onChange.accept(this.color);
    }
  }

  private void applyEdit() {
    this.color = Color.fromHsv(this.hue, this.saturation, this.value, this.alpha);
    this.preview.setPending(this.color);
    if (this.onChange != null) {
      this.onChange.accept(this.color);
    }
  }

  private void syncLeaves() {
    this.svSquare.setHue(this.hue);
    this.svSquare.setSaturationAndValue(this.saturation, this.value);
    this.hueStrip.setFraction(this.hue / 360f);
    if (this.alphaStrip != null) {
      this.alphaStrip.setFraction(this.alpha / 255f);
    }
    this.preview.setPending(this.color);
  }

  private static int[] hueStops() {
    return new int[] {
        0xFFFF0000, 0xFFFFFF00, 0xFF00FF00, 0xFF00FFFF, 0xFF0000FF, 0xFFFF00FF, 0xFFFF0000,
    };
  }

  private int[] alphaStops() {
    int rgb = this.color.rgb();
    return new int[] {rgb, 0xFF000000 | rgb};
  }

  public static Builder builder(String modId) {
    return new Builder(modId);
  }

  public static class Builder {
    private final String modId;

    private Color initialColor = Color.ofRgb(0xFFFFFF);
    private boolean allowAlpha = false;
    private List<Color> presets = List.of();
    private Consumer<Color> onChange = null;

    private Builder(String modId) {
      this.modId = modId;
    }

    public Builder initialColor(Color color) {
      this.initialColor = color;
      return this;
    }

    public Builder allowAlpha(boolean allowAlpha) {
      this.allowAlpha = allowAlpha;
      return this;
    }

    public Builder presets(List<Color> presets) {
      this.presets = presets;
      return this;
    }

    public Builder onChange(Consumer<Color> onChange) {
      this.onChange = onChange;
      return this;
    }

    public ColorPickerWidget build() {
      return new ColorPickerWidget(this);
    }
  }
}
