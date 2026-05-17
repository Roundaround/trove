package me.roundaround.trove.client.gui.widget;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.function.Consumer;

/**
 * Bordered-tick checkbox sibling to ToggleWidget. Mojang's
 * {@link net.minecraft.client.gui.components.Checkbox} ships an
 * equivalent visual but exposes no programmatic setter for its selected
 * state and only constructs through a private constructor — neither
 * survives the config-gui Control lifecycle, which has to push external
 * value changes (defaults reset, undo, sync-from-server) back onto the
 * widget. This widget re-renders the same four vanilla checkbox sprites
 * but keeps the selected field mutable so {@link #setValue(boolean)}
 * works without a rebuild.
 */
public class CheckboxWidget extends AbstractButton {
  public static final int BOX_SIZE = 20;
  private static final int BOX_PADDING = 8;

  private static final Identifier SPRITE_UNCHECKED =
      Identifier.withDefaultNamespace("widget/checkbox");
  private static final Identifier SPRITE_UNCHECKED_HIGHLIGHTED =
      Identifier.withDefaultNamespace("widget/checkbox_highlighted");
  private static final Identifier SPRITE_CHECKED =
      Identifier.withDefaultNamespace("widget/checkbox_selected");
  private static final Identifier SPRITE_CHECKED_HIGHLIGHTED =
      Identifier.withDefaultNamespace("widget/checkbox_selected_highlighted");

  private final Font font;
  private final Consumer<Boolean> valueChanged;
  private boolean selected;

  protected CheckboxWidget(
      int x,
      int y,
      int width,
      int height,
      Component label,
      Font font,
      boolean initialValue,
      Consumer<Boolean> valueChanged,
      Tooltip tooltip
  ) {
    super(x, y, width, height, label);
    this.font = font;
    this.selected = initialValue;
    this.valueChanged = valueChanged;
    if (tooltip != null) {
      this.setTooltip(tooltip);
    }
  }

  @Override
  public void onPress(InputWithModifiers input) {
    this.setValue(!this.selected);
  }

  public boolean getValue() {
    return this.selected;
  }

  public void setValue(boolean value) {
    if (this.selected == value) {
      return;
    }
    this.selected = value;
    if (this.valueChanged != null) {
      this.valueChanged.accept(value);
    }
  }

  public boolean toggle() {
    this.setValue(!this.selected);
    return this.selected;
  }

  @Override
  protected void updateWidgetNarration(NarrationElementOutput builder) {
  }

  @Override
  protected void extractContents(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
    Identifier sprite = boxSprite();
    context.blitSprite(
        RenderPipelines.GUI_TEXTURED,
        sprite,
        this.getX(),
        this.getY(),
        BOX_SIZE,
        BOX_SIZE
    );
    int textX = this.getX() + BOX_SIZE + BOX_PADDING;
    int textY = this.getY() + (this.getHeight() - this.font.lineHeight) / 2;
    int color = this.active ? 0xFFFFFFFF : 0xFFA0A0A0;
    context.text(this.font, this.getMessage(), textX, textY, color);
  }

  private Identifier boxSprite() {
    boolean highlighted = this.isFocused() || this.isHovered;
    if (this.selected) {
      return highlighted ? SPRITE_CHECKED_HIGHLIGHTED : SPRITE_CHECKED;
    }
    return highlighted ? SPRITE_UNCHECKED_HIGHLIGHTED : SPRITE_UNCHECKED;
  }

  public static Builder builder(Component label, Font font) {
    return new Builder(label, font);
  }

  public static class Builder {
    private final Component label;
    private final Font font;
    private int x = 0;
    private int y = 0;
    private int width = 0;
    private int height = BOX_SIZE;
    private boolean initialValue = false;
    private Consumer<Boolean> valueChanged = null;
    private Tooltip tooltip = null;

    private Builder(Component label, Font font) {
      this.label = label;
      this.font = font;
    }

    public Builder pos(int x, int y) {
      this.x = x;
      this.y = y;
      return this;
    }

    public Builder size(int width, int height) {
      this.width = width;
      this.height = height;
      return this;
    }

    public Builder selected(boolean v) {
      this.initialValue = v;
      return this;
    }

    public Builder onChange(Consumer<Boolean> cb) {
      this.valueChanged = cb;
      return this;
    }

    public Builder tooltip(Tooltip tooltip) {
      this.tooltip = tooltip;
      return this;
    }

    public CheckboxWidget build() {
      int w = this.width > 0
          ? this.width
          : BOX_SIZE + BOX_PADDING + this.font.width(this.label);
      return new CheckboxWidget(
          this.x, this.y, w, this.height,
          this.label, this.font,
          this.initialValue, this.valueChanged, this.tooltip);
    }
  }
}
