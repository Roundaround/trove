package me.roundaround.trove.config.option;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;

import me.roundaround.trove.config.ConfigPath;
import me.roundaround.trove.config.manage.ModConfig;
import me.roundaround.trove.config.manage.ModConfigImpl;
import me.roundaround.trove.config.panic.IllegalArgumentPanic;
import me.roundaround.trove.config.panic.Panic;
import me.roundaround.trove.observable.Computed;
import me.roundaround.trove.observable.Observable;
import me.roundaround.trove.observable.Subject;
import net.minecraft.network.chat.Component;

/**
 * Base container class for a mod configuration option.
 *
 * @param <D> The data type represented by this config option. Must be
 *            immutable.
 */
public abstract class ConfigOption<D> {
  private final ConfigPath path;
  private final Component label;
  private final Component description;
  private final D defaultValue;
  private final boolean noGui;
  private final Function<D, String> toStringFunction;
  private final List<String> comment;
  private final List<Validator<D>> validators;
  private final Consumer<ConfigOption<D>> onUpdate;
  private final DisabledValueBehavior disabledValueBehavior;
  private final Function<ConfigOption<D>, D> disabledValueSupplier;

  public final Subject<D> pendingValue;
  public final Subject<D> savedValue;
  public final Subject<Boolean> isDisabled;
  public final Subject<Boolean> isDirty;
  public final Observable<Boolean> isPendingDefault;
  public final Observable<Boolean> isDefault;

  private String modId;

  protected <C extends ConfigOption<D>, B extends AbstractBuilder<D, C, B>> ConfigOption(
      AbstractBuilder<D, C, B> builder) {
    this(builder.path, builder.label, builder.description, builder.defaultValue, builder.noGui,
        builder.toStringFunction, builder.comment, builder.validators, builder.onUpdate, builder.disabledValueBehavior,
        builder.disabledValueSupplier);
  }

  protected <C extends ConfigOption<D>> ConfigOption(
      ConfigPath path,
      Component label,
      Component description,
      D defaultValue,
      boolean noGui,
      Function<D, String> toStringFunction,
      List<String> comment,
      List<Validator<D>> validators,
      Consumer<ConfigOption<D>> onUpdate,
      DisabledValueBehavior disabledValueBehavior,
      Function<ConfigOption<D>, D> disabledValueSupplier) {
    this.path = path;
    this.label = label;
    this.description = description;
    this.defaultValue = defaultValue;
    this.noGui = noGui;
    this.toStringFunction = toStringFunction;
    this.comment = comment;
    this.validators = validators;
    this.onUpdate = onUpdate;
    this.disabledValueBehavior = disabledValueBehavior;
    this.disabledValueSupplier = disabledValueSupplier;

    this.pendingValue = Subject.of(this.defaultValue).distinct(this::areValuesEqual).cold();
    this.savedValue = Subject.of(this.defaultValue).distinct(this::areValuesEqual);
    this.isDisabled = Subject.of(false);
    this.isDirty = Computed.writable(this.pendingValue, this.savedValue, (pendingValue, savedValue) -> {
      return !this.areValuesEqual(pendingValue, savedValue);
    });
    this.isPendingDefault = Computed.of(this.pendingValue, (pendingValue) -> {
      return this.areValuesEqual(pendingValue, this.defaultValue);
    });
    this.isDefault = Computed.of(this.savedValue, (savedValue) -> {
      return this.areValuesEqual(savedValue, this.defaultValue);
    });
  }

  public void setModId(String modId) {
    this.modId = modId;
  }

  public String getModId() {
    return this.modId;
  }

  public String getGroup() {
    return this.getPath().getGroup();
  }

  public String getId() {
    return this.getPath().getId();
  }

  public ConfigPath getPath() {
    return this.path;
  }

  public Component getLabel() {
    if (this.label == null) {
      return this.getDefaultLabel();
    }
    return this.label;
  }

  /**
   * The explicit, translatable tooltip description for this option, or
   * {@code null} if none was set on the builder.
   *
   * <p>Unlike {@link #getLabel()}, this getter deliberately does NOT fall back
   * to a derived translatable component. A tooltip description must render
   * nothing when neither an explicit value nor a present lang key exists, and a
   * {@link Component} cannot answer whether its key resolves without
   * client-side {@code I18n}. The config module therefore exposes raw
   * ingredients only: the explicit override here and the derived key string via
   * {@link #getDefaultDescriptionKey()}. The client-side config-gui module
   * decides whether to render the derived key by probing {@code I18n.exists}.
   *
   * <p>This is distinct from {@link #getComment()}, which is the non-i18n
   * English text written into the TOML config file.
   */
  public Component getDescription() {
    return this.description;
  }

  public List<String> getComment() {
    return this.comment;
  }

  public boolean hasGuiControl() {
    return !this.noGui;
  }

  public boolean isDisabled() {
    return this.isDisabled.get();
  }

  public D getValue() {
    return this.savedValue.get();
  }

  public D getPendingValue() {
    if (this.isDisabled()) {
      return switch (this.disabledValueBehavior) {
        case DEFAULT -> this.getDefaultValue();
        case STORED -> this.getValue();
        case PRODUCE -> this.disabledValueSupplier.apply(this);
      };
    }
    return this.pendingValue.get();
  }

  public final String getPendingValueAsString() {
    return this.getValueAsString(this.getPendingValue());
  }

  public String getValueAsString(D value) {
    return this.toStringFunction.apply(value);
  }

  public D getDefaultValue() {
    return this.defaultValue;
  }

  /**
   * Mark whether this ConfigOption should be disabled.
   */
  public void setDisabled(boolean disabled) {
    this.isDisabled.set(disabled);
  }

  /**
   * Manually mark this ConfigOption is dirty, which will force it to write its
   * value to the store.
   */
  public void markDirty() {
    this.isDirty.set(true);
  }

  /**
   * Whether this ConfigOption has pending changes to its value.
   */
  public boolean isDirty() {
    return this.isDirty.get();
  }

  /**
   * Whether this ConfigOption's pending value is equal to the default.
   */
  public boolean isPendingDefault() {
    return this.isPendingDefault.get();
  }

  /**
   * Whether this ConfigOption's value is different from the default.
   */
  public boolean isDefault() {
    return this.isDefault.get();
  }

  /**
   * By default, ConfigOptions will simply use
   * {@link Objects#equals(Object, Object)} in change detection. In most
   * cases, this should be sufficient. Override this method to implement your own
   * custom equality check.
   */
  protected boolean areValuesEqual(D a, D b) {
    return Objects.equals(a, b);
  }

  protected Component getDefaultLabel() {
    return Component.translatable(this.modId + "." + this.path.toString(".") + ".label");
  }

  /**
   * The derived lang key for this option's tooltip description, mirroring
   * {@link #getDefaultLabel()}'s formula but with a {@code .tooltip} suffix
   * (e.g. {@code modid.group.id.tooltip}).
   *
   * <p>Returns the raw key {@link String} (not a {@link Component}) on purpose:
   * the client-side config-gui needs to run {@code I18n.exists(key)} before
   * deciding to render the line, and {@code I18n} is a client-only type that
   * must not be imported by this loader- and client-agnostic module.
   */
  public String getDefaultDescriptionKey() {
    return this.modId + "." + this.path.toString(".") + ".tooltip";
  }

  public void setValue(D pendingValue) {
    if (this.isDisabled()) {
      return;
    }
    this.pendingValue.set(pendingValue);
  }

  /**
   * Marks the value as saved and updates any subscribed listeners. By default,
   * this is called after
   * {@link ModConfig#writeToStore()} successfully writes any pending values to
   * file. Usually you will
   * not need to call this yourself.
   */
  public void commit() {
    this.savedValue.set(this.getPendingValue());
  }

  /**
   * Sets the ConfigOption to its default value using {@link #setValue}, meaning
   * that the update won't take
   * effect until it is committed to file with
   * {@link ModConfigImpl#writeToStore()}.
   */
  public void setDefault() {
    this.setValue(this.getDefaultValue());
  }

  /**
   * Reverts the pending ConfigOption back to the committed value.
   */
  public void revert() {
    if (!this.isDirty()) {
      return;
    }
    this.setValue(this.getValue());
  }

  public boolean validate(D value) {
    if (this.validators.isEmpty()) {
      return true;
    }
    return this.validators.stream().allMatch((validator) -> validator.validate(value, this));
  }

  @SuppressWarnings("unchecked")
  public void deserialize(Object data) {
    this.setValue((D) data);
  }

  public Object serialize() {
    return this.getPendingValue();
  }

  public void update() {
    this.onUpdate.accept(this);
  }

  public enum DisabledValueBehavior {
    DEFAULT, STORED, PRODUCE
  }

  public static abstract class AbstractBuilder<D, C extends ConfigOption<D>, B extends AbstractBuilder<D, C, B>> {
    protected final ConfigPath path;
    protected Component label = null;
    protected Component description = null;
    protected D defaultValue;
    protected boolean noGui = false;
    protected Function<D, String> toStringFunction = Object::toString;
    protected List<String> comment = new ArrayList<>();
    protected List<Validator<D>> validators = new ArrayList<>();
    protected Consumer<ConfigOption<D>> onUpdate = (option) -> {
    };
    protected boolean allowNullDefault = false;
    private DisabledValueBehavior disabledValueBehavior = DisabledValueBehavior.STORED;
    private Function<ConfigOption<D>, D> disabledValueSupplier = null;

    protected AbstractBuilder(ConfigPath path) {
      this.path = path;
    }

    public B setLabel(String i18nKey) {
      this.label = Component.translatable(i18nKey);
      return this.self();
    }

    public B setLabel(Component label) {
      this.label = label;
      return this.self();
    }

    /**
     * Set an explicit, translatable tooltip description for this option by lang
     * key. The given key is wrapped in {@link Component#translatable(String)}.
     * An explicitly-set description is shown unconditionally in the config-gui
     * tooltip (no {@code I18n.exists} gate). This is separate from
     * {@link #setComment} (the non-i18n TOML comment).
     */
    public B setDescription(String i18nKey) {
      this.description = Component.translatable(i18nKey);
      return this.self();
    }

    /**
     * Set an explicit tooltip description {@link Component} for this option. An
     * explicitly-set description is shown unconditionally in the config-gui
     * tooltip. This is separate from {@link #setComment} (the non-i18n TOML
     * comment).
     */
    public B setDescription(Component description) {
      this.description = description;
      return this.self();
    }

    public B setDefaultValue(D defaultValue) {
      this.defaultValue = defaultValue;
      return this.self();
    }

    public B hideFromConfigScreen() {
      this.noGui = true;
      return this.self();
    }

    public B setToStringFunction(Function<D, String> toStringFunction) {
      this.toStringFunction = toStringFunction;
      return this.self();
    }

    public B setComment(String comment) {
      this.comment = List.of(comment);
      return this.self();
    }

    public B setComment(String... comment) {
      this.comment = List.of(comment);
      return this.self();
    }

    public B setComment(Collection<String> comment) {
      this.comment = List.copyOf(comment);
      return this.self();
    }

    public B setValidators(Collection<Validator<D>> validators) {
      this.validators = List.copyOf(validators);
      return this.self();
    }

    public B addValidator(Validator<D> validator) {
      this.validators.add(validator);
      return this.self();
    }

    public B onUpdate(Consumer<ConfigOption<D>> onUpdate) {
      this.onUpdate = onUpdate;
      return this.self();
    }

    public B allowNullDefaultValue() {
      this.allowNullDefault = true;
      return this.self();
    }

    public B defaultWhenDisabled() {
      this.disabledValueBehavior = DisabledValueBehavior.DEFAULT;
      return this.self();
    }

    public B storedWhenDisabled() {
      this.disabledValueBehavior = DisabledValueBehavior.STORED;
      return this.self();
    }

    public B valueWhenDisabled(Function<ConfigOption<D>, D> valueSupplier) {
      this.disabledValueBehavior = DisabledValueBehavior.PRODUCE;
      this.disabledValueSupplier = valueSupplier;
      return this.self();
    }

    protected void validate() {
      if (!this.allowNullDefault && this.defaultValue == null) {
        Panic.panic(new IllegalArgumentPanic(
            "All config options must have a non-null default value or explicitly set the flag allowing null"));
      }
    }

    @SuppressWarnings("unchecked")
    private B self() {
      return (B) this;
    }

    protected abstract C buildInternal();

    public final C build() {
      this.validate();
      return this.buildInternal();
    }
  }

  @FunctionalInterface
  public interface Validator<D> {
    boolean validate(D value, ConfigOption<D> option);
  }
}
