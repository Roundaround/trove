package me.roundaround.trove.client.gui.widget.config;

import me.roundaround.trove.client.gui.layout.linear.LinearLayoutWidget;
import me.roundaround.trove.client.gui.util.Axis;
import me.roundaround.trove.client.gui.util.GuiUtil;
import me.roundaround.trove.config.option.ConfigOption;
import me.roundaround.trove.observable.Observable;
import me.roundaround.trove.observable.Subject;
import me.roundaround.trove.observable.Subscription;
import net.minecraft.client.Minecraft;

public abstract class Control<D, O extends ConfigOption<D>> extends LinearLayoutWidget {
  protected final Minecraft client;
  protected final O option;

  // Subject (not plain boolean) so consumers can observe validity transitions
  // — e.g., ConfigScreen wires its save button's `active` flag to the aggregate
  // of every contained Control's validity. Starts true; subclasses flip it on
  // their first `initSubscriptions()` -> `update(...)` callback based on the
  // option's pending value.
  protected final Subject<Boolean> valid = Subject.of(true);

  protected boolean forcedDisabled = false;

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
    return this.valid.get();
  }

  public Observable<Boolean> validObservable() {
    return this.valid;
  }

  public void markValid() {
    this.valid.set(true);
  }

  public void markInvalid() {
    this.valid.set(false);
  }

  public Subscription initSubscriptions() {
    return Observable.subscribeAll(
        this.getOption().pendingValue,
        this.getOption().isDisabled,
        (value, isDisabled) -> this.update(value, isDisabled || this.forcedDisabled));
  }

  /**
   * Force this control into its disabled presentation regardless of the
   * option's own disabled state — the read-only config screen's mechanism.
   * Purely a view-layer override; the option itself is never touched.
   */
  public void setForcedDisabled(boolean forcedDisabled) {
    this.forcedDisabled = forcedDisabled;
    this.update(this.option.getPendingValue(), this.option.isDisabled() || forcedDisabled);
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
