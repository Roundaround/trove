package me.roundaround.trove.client.gui.widget.config;

import me.roundaround.trove.client.gui.icon.BuiltinIcon;
import me.roundaround.trove.client.gui.screen.ColorPickerSubScreen;
import me.roundaround.trove.client.gui.screen.ConfigScreen;
import me.roundaround.trove.client.gui.util.GuiUtil;
import me.roundaround.trove.client.gui.util.IntRect;
import me.roundaround.trove.client.gui.widget.IconButtonWidget;
import me.roundaround.trove.client.gui.widget.drawable.DrawableWidget;
import me.roundaround.trove.config.option.ColorConfigOption;
import me.roundaround.trove.config.panic.IllegalStatePanic;
import me.roundaround.trove.config.panic.Panic;
import me.roundaround.trove.util.Color;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

import java.util.function.Supplier;

/**
 * Inline row control for {@link ColorConfigOption}: a live swatch, the hex
 * text field (mirroring {@link TextControl}'s validate/mark wiring), and a
 * brush button opening {@link ColorPickerSubScreen}.
 */
public class ColorControl extends Control<Color, ColorConfigOption> {
  private final EditBox textField;
  private final IconButtonWidget brushButton;

  public ColorControl(Minecraft client, ColorConfigOption option, int width, int height) {
    super(client, option, width, height);

    this.add(new SwatchWidget(height, option::getPendingValue), (parent, self) -> {
      self.setSize(parent.getHeight(), parent.getHeight());
    });

    this.textField = this.add(
        new EditBox(client.font, width, height, this.option.getLabel()), (parent, self) -> {
          int inputWidth = parent.getWidth() - 2 * parent.getHeight() - 2 * parent.getSpacing();
          self.setSize(inputWidth, parent.getHeight());
        });
    this.textField.setMaxLength(9);
    this.textField.setValue(this.option.getPendingValueAsString());
    this.textField.setResponder(this::onTextChanged);

    this.brushButton = this.add(
        IconButtonWidget.builder(BuiltinIcon.BRUSH_18, option.getModId())
            .onPress((button) -> {
              if (!(GuiUtil.getCurrentScreen(client) instanceof ConfigScreen screen)) {
                Panic.panic(
                    new IllegalStatePanic("Sub-screens can only be created from ConfigScreens."),
                    option.getModId());
                return;
              }
              GuiUtil.setScreen(new ColorPickerSubScreen(screen, this.option));
            })
            .messageAndTooltip(Component.translatable(option.getModId() + ".trove.color.pick"))
            .build(), (parent, self) -> {
          self.setSize(parent.getHeight(), parent.getHeight());
        });
  }

  @Override
  public void markInvalid() {
    this.textField.setTextColor(GuiUtil.ERROR_COLOR);
    super.markInvalid();
  }

  @Override
  public void markValid() {
    this.textField.setTextColor(GuiUtil.LABEL_COLOR);
    super.markValid();
  }

  @Override
  protected void update(Color value, boolean isDisabled) {
    this.textField.active = !isDisabled;
    this.textField.setEditable(!isDisabled);
    this.brushButton.active = !isDisabled;

    // Leave the field alone while its text already parses to the pending value,
    // so a picker echo doesn't clobber in-progress (e.g. lowercase) typing.
    Color typed = Color.parse(this.textField.getValue());
    if (typed == null || typed.argb() != value.argb()) {
      this.textField.setValue(value.toHex());
      this.markValid();
    }
  }

  private void onTextChanged(String text) {
    Color parsed = Color.parse(text);
    if (parsed == null) {
      this.markInvalid();
      return;
    }
    if (!this.option.isAlphaAllowed()) {
      parsed = parsed.withAlpha(0xFF);
    }
    if (!this.option.validate(parsed)) {
      this.markInvalid();
      return;
    }

    this.option.setValue(parsed);
    this.markValid();
  }

  private static class SwatchWidget extends DrawableWidget {
    private static final int CHECKER_LIGHT = 0xFFCCCCCC;
    private static final int CHECKER_DARK = 0xFF808080;

    private final Supplier<Color> color;

    SwatchWidget(int size, Supplier<Color> color) {
      super(size, size);
      this.color = color;
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
      IntRect bounds = IntRect.byDimensions(this.getX(), this.getY(), this.getWidth(), this.getHeight());
      int cell = Math.max(2, bounds.getHeight() / 2);
      for (int row = 0; row * cell < bounds.getHeight(); row++) {
        for (int col = 0; col * cell < bounds.getWidth(); col++) {
          int left = bounds.left() + col * cell;
          int top = bounds.top() + row * cell;
          context.fill(left, top, Math.min(left + cell, bounds.right()), Math.min(top + cell, bounds.bottom()),
              (row + col) % 2 == 0 ? CHECKER_LIGHT : CHECKER_DARK);
        }
      }
      GuiUtil.fill(context, bounds, this.color.get().argb());
      GuiUtil.drawStrokedRectangle(context, bounds, GuiUtil.genColorInt(0, 0, 0));
    }
  }
}
