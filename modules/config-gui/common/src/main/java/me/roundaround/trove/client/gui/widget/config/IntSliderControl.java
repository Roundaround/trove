package me.roundaround.trove.client.gui.widget.config;

import me.roundaround.trove.client.gui.icon.BuiltinIcon;
import me.roundaround.trove.client.gui.layout.linear.LinearLayoutWidget;
import me.roundaround.trove.client.gui.widget.IconButtonWidget;
import me.roundaround.trove.client.gui.widget.IntSliderWidget;
import me.roundaround.trove.config.option.IntConfigOption;
import me.roundaround.trove.config.panic.IllegalArgumentPanic;
import me.roundaround.trove.config.panic.Panic;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

public class IntSliderControl extends Control<Integer, IntConfigOption> {
  private final IntSliderWidget slider;
  private final IconButtonWidget plusButton;
  private final IconButtonWidget minusButton;

  public IntSliderControl(Minecraft client, IntConfigOption option, int width, int height) {
    super(client, option, width, height);

    if (!this.option.useSlider() || this.option.getMinValue() == null || this.option.getMaxValue() == null) {
      Panic.panic(new IllegalArgumentPanic(
              "IntConfigOption must use slider and have min and max values to use IntSliderControl"),
          this.getOption().getModId()
      );
    }

    this.slider = this.add(new IntSliderWidget(width, height, this.option.getMinValue(), this.option.getMaxValue(),
        this.option.getPendingValue(), this::step, this::onSliderChanged, this::getValueAsText
    ), (parent, self) -> {
      int sliderWidth = parent.getWidth();
      if (this.option.showStepButtons()) {
        sliderWidth -= IconButtonWidget.SIZE_S + parent.getSpacing();
      }

      self.setSize(sliderWidth, parent.getHeight());
    });

    if (this.option.showStepButtons()) {
      String modId = this.getOption().getModId();
      int step = this.getOption().getStep();
      LinearLayoutWidget stepColumn = LinearLayoutWidget.vertical();

      this.plusButton = stepColumn.add(IconButtonWidget.builder(BuiltinIcon.PLUS_9, modId)
          .small()
          .messageAndTooltip(Component.translatable(modId + ".trove.step_up.tooltip", step))
          .onPress((button) -> this.getOption().increment())
          .build());
      this.minusButton = stepColumn.add(IconButtonWidget.builder(BuiltinIcon.MINUS_9, modId)
          .small()
          .messageAndTooltip(Component.translatable(modId + ".trove.step_down.tooltip", step))
          .onPress((button) -> this.getOption().decrement())
          .build());

      this.add(stepColumn, (parent, self) -> {
        self.spacing(parent.getHeight() - 2 * IconButtonWidget.SIZE_S);
      });
    } else {
      this.plusButton = null;
      this.minusButton = null;
    }
  }

  @Override
  protected void update(Integer value, boolean isDisabled) {
    IntConfigOption option = this.getOption();

    this.slider.active = !isDisabled;
    this.slider.setIntValue(value);

    if (option.showStepButtons()) {
      this.plusButton.active = !isDisabled && option.canIncrement();
      this.minusButton.active = !isDisabled && option.canDecrement();
    }
  }

  private int step(int multi) {
    this.getOption().step(multi);
    return this.getOption().getPendingValue();
  }

  private void onSliderChanged(int value) {
    this.option.setValue(value);
  }

  private Component getValueAsText(int value) {
    return Component.literal(this.option.getValueAsString(value));
  }
}
