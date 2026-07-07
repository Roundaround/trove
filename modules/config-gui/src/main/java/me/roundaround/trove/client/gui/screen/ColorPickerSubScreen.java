package me.roundaround.trove.client.gui.screen;

import me.roundaround.trove.client.gui.widget.color.ColorPickerWidget;
import me.roundaround.trove.config.option.ColorConfigOption;
import me.roundaround.trove.util.Color;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/** Full-screen picker host for {@link ColorConfigOption}; opened by {@link ColorControl}'s brush button. */
public class ColorPickerSubScreen extends ConfigOptionSubScreen<Color, ColorConfigOption> {
  private final Component helpArrowsText;
  private final Component helpMultiText;

  private ColorPickerWidget picker;

  public ColorPickerSubScreen(ConfigScreen parent, ColorConfigOption option) {
    super(option.getLabel(), parent, option);

    this.helpArrowsText = Component.translatable(this.modId + ".trove.help.color.arrows");
    this.helpMultiText = Component.translatable(this.modId + ".trove.help.color.multi");
  }

  @Override
  protected void initElements() {
    this.picker = ColorPickerWidget.builder(this.modId)
        .initialColor(this.getValue())
        .allowAlpha(this.getOption().isAlphaAllowed())
        .presets(this.getOption().getPresets())
        .onChange(this::setValue)
        .build();

    this.nonPositioningRoot.add(this.picker, (parent, self) -> {
      self.setPosition(
          parent.getX() + (parent.getWidth() - self.getWidth()) / 2,
          parent.getY() + (parent.getHeight() - self.getHeight()) / 2);
    });

    // External changes (reset-to-default, programmatic setValue) flow into the
    // picker; its ARGB identity check keeps the edit->option->picker echo inert.
    this.subscriptions.add(this.getOption().pendingValue.subscribe(this.picker::setColor));

    super.initElements();
  }

  @Override
  protected List<Component> getHelpText() {
    List<Component> lines = new ArrayList<>(super.getHelpText());
    lines.add(this.helpArrowsText);
    lines.add(this.helpMultiText);
    return lines;
  }
}
