package me.roundaround.trove.client.gui.widget.config;

import me.roundaround.trove.client.gui.widget.CheckboxWidget;
import me.roundaround.trove.config.option.BooleanConfigOption;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

public class CheckboxControl extends Control<Boolean, BooleanConfigOption> {
  private final CheckboxWidget checkbox;

  public CheckboxControl(Minecraft client, BooleanConfigOption option, int width, int height) {
    super(client, option, width, height);

    this.checkbox = this.add(
        CheckboxWidget.builder(Component.empty(), client.font)
            .size(CheckboxWidget.BOX_SIZE, CheckboxWidget.BOX_SIZE)
            .selected(this.option.getPendingValue())
            .onChange(this.option::setValue)
            .build()
    );
  }

  @Override
  protected void update(Boolean value, boolean isDisabled) {
    this.checkbox.active = !isDisabled;
    this.checkbox.setValue(value != null && value);
  }
}
