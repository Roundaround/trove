package me.roundaround.trove.client.gui.widget.config;

import me.roundaround.trove.config.option.*;
import me.roundaround.trove.config.panic.IllegalStatePanic;
import me.roundaround.trove.config.panic.Panic;
import me.roundaround.trove.config.value.*;
import net.minecraft.client.Minecraft;
import java.io.Serial;
import java.util.HashMap;

public class ControlRegistry {
  private static final HashMap<Class<?>, Control.ControlFactory<?, ?>> byClazz = new HashMap<>();
  private static final HashMap<Class<?>, Control.ControlFactory<?, ?>> byOptionListClazz = new HashMap<>();
  private static final HashMap<String, Control.ControlFactory<?, ?>> byId = new HashMap<>();

  static {
    registerDefaults();
  }

  private ControlRegistry() {
  }

  private static void registerDefaults() {
    try {
      register(BooleanConfigOption.class, ControlRegistry::booleanControlFactory);
      register(StringConfigOption.class, TextControl::new);
      register(IntConfigOption.class, ControlRegistry::intControlFactory);
      register(FloatConfigOption.class, ControlRegistry::floatControlFactory);
      register(ColorConfigOption.class, ColorControl::new);
      registerOptionList(Difficulty.class);
      registerOptionList(GameType.class);
      registerOptionList(GuiAlignment.class);
      registerOptionList(GuiAlignmentWithCenter.class);
      registerOptionList(GuiTheme.class);
    } catch (RegistrationException e) {
      Panic.panic(new IllegalStatePanic("There was an error registering the built-in control factories!", e));
    }
  }

  public static <D, T extends ConfigOption<D>> void register(
      Class<T> clazz, Control.ControlFactory<D, T> factory
  ) throws RegistrationException {
    if (byClazz.containsKey(clazz)) {
      throw new RegistrationException();
    }
    byClazz.put(clazz, factory);
  }

  public static <S extends EnumValue<S>> void registerOptionList(Class<S> clazz) throws RegistrationException {
    registerOptionList(clazz, EnumCycleControl::new);
  }

  public static <S extends EnumValue<S>, T extends EnumConfigOption<S>> void registerOptionList(
      Class<S> clazz, Control.ControlFactory<S, T> factory
  ) throws RegistrationException {
    if (byOptionListClazz.containsKey(clazz)) {
      throw new RegistrationException();
    }
    byOptionListClazz.put(clazz, factory);
  }

  public static <D, T extends ConfigOption<D>> void register(
      String id, Control.ControlFactory<D, T> factory
  ) throws RegistrationException {
    if (byId.containsKey(id)) {
      throw new RegistrationException();
    }
    byId.put(id, factory);
  }

  @SuppressWarnings("unchecked")
  public static <D, T extends ConfigOption<D>> Control.ControlFactory<D, T> getControlFactory(T configOption)
      throws NotRegisteredException {
    String id = configOption.getId();
    if (byId.containsKey(id)) {
      return (Control.ControlFactory<D, T>) byId.get(id);
    }

    Class<?> clazz = configOption.getClass();
    if (byClazz.containsKey(clazz)) {
      return (Control.ControlFactory<D, T>) byClazz.get(clazz);
    }

    if (clazz.equals(EnumConfigOption.class)) {
      Class<?> subClazz = configOption.getValue().getClass();
      if (byOptionListClazz.containsKey(subClazz)) {
        return (Control.ControlFactory<D, T>) byOptionListClazz.get(subClazz);
      }
    }

    throw new NotRegisteredException();
  }

  public static class RegistrationException extends Exception {
    @Serial
    private static final long serialVersionUID = 6700515423205896696L;
  }

  public static class NotRegisteredException extends Exception {
    @Serial
    private static final long serialVersionUID = -860661609717794905L;
  }

  private static Control<Boolean, BooleanConfigOption> booleanControlFactory(
      Minecraft client, BooleanConfigOption option, int width, int height
  ) {
    Control.ControlFactory<Boolean, BooleanConfigOption> constructor = option.useCheckbox() ?
        CheckboxControl::new :
        ToggleControl::new;
    return constructor.create(client, option, width, height);
  }

  private static Control<Integer, IntConfigOption> intControlFactory(
      Minecraft client, IntConfigOption option, int width, int height
  ) {
    Control.ControlFactory<Integer, IntConfigOption> constructor = option.useSlider() ?
        IntSliderControl::new :
        IntTextControl::new;
    return constructor.create(client, option, width, height);
  }

  private static Control<Float, FloatConfigOption> floatControlFactory(
      Minecraft client, FloatConfigOption option, int width, int height
  ) {
    Control.ControlFactory<Float, FloatConfigOption> constructor = option.useSlider() ?
        FloatSliderControl::new :
        FloatTextControl::new;
    return constructor.create(client, option, width, height);
  }
}
