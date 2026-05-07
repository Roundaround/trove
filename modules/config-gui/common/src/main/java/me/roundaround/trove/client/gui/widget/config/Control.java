package me.roundaround.trove.client.gui.widget.config;

import me.roundaround.trove.client.gui.layout.linear.LinearLayoutWidget;
import me.roundaround.trove.client.gui.util.Axis;
import me.roundaround.trove.client.gui.util.GuiUtil;
import me.roundaround.trove.config.option.ConfigOption;
import me.roundaround.trove.observable.Observable;
import me.roundaround.trove.observable.Subscription;
import net.minecraft.client.Minecraft;

public abstract class Control<D, O extends ConfigOption<D>> extends LinearLayoutWidget {
  protected final Minecraft client;
  protected final O option;

  protected boolean valid;

  protected Control(Minecraft client, O option, int width, int height) {
    super(Axis.HORIZONTAL, width, height);

    this.client = client;
    this.option = option;

    this.spacing(GuiUtil.PADDING / 2).mainAxisContentAlignEnd().defaultOffAxisContentAlignCenter();
  }

  public O getOption() {
    return this.option;
  }

  public boolean isValid() {
    return this.valid;
  }

  public void markValid() {
    this.valid = true;
  }

  public void markInvalid() {
    this.valid = false;
  }

  public Subscription initSubscriptions() {
    return Observable.subscribeAll(
        this.getOption().pendingValue,
        this.getOption().isDisabled,
        this::update);
  }

  public void tick() {
  }

  protected void update(D value, boolean isDisabled) {
  }

  @FunctionalInterface
  public interface ControlFactory<D, O extends ConfigOption<D>> {
    Control<D, O> create(Minecraft client, O option, int width, int height);
  }
}
