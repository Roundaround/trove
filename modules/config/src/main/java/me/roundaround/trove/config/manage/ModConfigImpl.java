package me.roundaround.trove.config.manage;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;

import me.roundaround.trove.config.ConfigPath;
import me.roundaround.trove.config.ConnectedWorldContext;
import me.roundaround.trove.config.option.ConfigOption;
import me.roundaround.trove.env.Env;
import me.roundaround.trove.observable.Subscription;
import net.minecraft.network.chat.Component;

public abstract class ModConfigImpl implements ModConfig {
  protected final String modId;
  protected final String configId;
  protected final int configVersion;
  protected final LinkedHashMap<String, ArrayList<ConfigOption<?>>> byGroup = new LinkedHashMap<>();
  protected final LinkedHashMap<ConfigPath, ConfigOption<?>> byPath = new LinkedHashMap<>();
  protected final HashMap<ConfigPath, Env> envType = new HashMap<>();
  protected final HashSet<ConfigPath> noGuiControl = new HashSet<>();
  protected final HashSet<ConfigPath> singlePlayerOnly = new HashSet<>();
  protected final HashSet<ConfigPath> serverOrSinglePlayer = new HashSet<>();
  protected final List<Subscription> subscriptions = new ArrayList<>();

  protected int storeSuppliedVersion;
  protected boolean isInitialized = false;

  protected ModConfigImpl(String modId) {
    this(modId, 1);
  }

  protected ModConfigImpl(String modId, String configId) {
    this(modId, configId, 1);
  }

  protected ModConfigImpl(String modId, int configVersion) {
    this(modId, modId, configVersion);
  }

  protected ModConfigImpl(String modId, String configId, int configVersion) {
    this.modId = modId;
    this.configId = configId;
    this.configVersion = configVersion;
    ModConfigRegistry.register(this);
  }

  public final void init() {
    if (this.isInitialized) {
      return;
    }
    this.initializeStore();
    this.isInitialized = true;
  }

  protected abstract void registerOptions();

  @Override
  public void syncWithStore() {
    this.clear();
    this.registerOptions();
    ModConfig.super.syncWithStore();
  }

  @Override
  public boolean isInitialized() {
    return this.isInitialized;
  }

  @Override
  public Component getLabel() {
    return Component.translatable(this.getModId() + "." + this.getConfigId() + ".title");
  }

  @Override
  public String getModId() {
    return this.modId;
  }

  @Override
  public int getVersion() {
    return this.configVersion;
  }

  public String getConfigId() {
    return this.configId;
  }

  @Override
  public ConfigOption<?> getByPath(String path) {
    return this.getByPath(ConfigPath.parse(path));
  }

  @Override
  public ConfigOption<?> getByPath(ConfigPath path) {
    return this.byPath.get(path);
  }

  @Override
  public void clear() {
    this.byGroup.clear();
    this.byPath.clear();
  }

  protected boolean isActive(ConfigOption<?> option) {
    ConfigPath path = option.getPath();

    Env envType = this.envType.get(path);
    if (envType != null && envType != Env.current()) {
      return false;
    }

    if (this.singlePlayerOnly.contains(path) && !ConnectedWorldContext.isSinglePlayer()) {
      return false;
    }

    if (this.serverOrSinglePlayer.contains(path) &&
        !(Env.current() == Env.SERVER ||
            ConnectedWorldContext.isSinglePlayer())) {
      return false;
    }

    return true;
  }

  protected boolean shouldShowGuiControl(ConfigOption<?> option) {
    if (!this.isActive(option)) {
      return false;
    }
    return !this.noGuiControl.contains(option.getPath());
  }

  @Override
  public List<ConfigOption<?>> getAll() {
    return this.byPath.values().stream().filter(this::isActive).toList();
  }

  protected Map<String, List<ConfigOption<?>>> getByGroup(Predicate<ConfigOption<?>> predicate) {
    LinkedHashMap<String, List<ConfigOption<?>>> map = new LinkedHashMap<>();
    this.byGroup.forEach((group, options) -> {
      List<ConfigOption<?>> filtered = options.stream().filter(predicate).toList();
      if (!filtered.isEmpty()) {
        map.put(group, filtered);
      }
    });
    return Collections.unmodifiableMap(map);
  }

  @Override
  public Map<String, List<ConfigOption<?>>> getByGroup() {
    return this.getByGroup(this::isActive);
  }

  @Override
  public Map<String, List<ConfigOption<?>>> getByGroupWithGuiControl() {
    return this.getByGroup(this::shouldShowGuiControl);
  }

  @Override
  public void setStoreSuppliedVersion(int version) {
    this.storeSuppliedVersion = version;
  }

  @Override
  public int getStoreSuppliedVersion() {
    return this.storeSuppliedVersion;
  }

  protected <T extends ConfigOption<?>> T register(T option) {
    option.setModId(this.modId);
    option.pendingValue.subscribe(this::refresh);

    this.byGroup.computeIfAbsent(option.getGroup(), (group) -> new ArrayList<>()).add(option);
    this.byPath.put(option.getPath(), option);

    return option;
  }

  protected <T extends ConfigOption<?>> RegistrationBuilder<T> buildRegistration(T option) {
    return new RegistrationBuilder<>(option, (builder) -> {
      T outOption = this.register(option);
      ConfigPath path = outOption.getPath();
      if (builder.envType != null) {
        this.envType.put(path, builder.envType);
      }
      if (builder.noGuiControl) {
        this.noGuiControl.add(path);
      }
      if (builder.singlePlayerOnly) {
        this.singlePlayerOnly.add(path);
      }
      if (builder.serverOrSinglePlayer) {
        this.serverOrSinglePlayer.add(path);
      }
      return outOption;
    });
  }

  public static class RegistrationBuilder<T extends ConfigOption<?>> {
    protected final T option;
    protected final Function<? super RegistrationBuilder<T>, T> onCommit;

    protected Env envType = null;
    protected boolean noGuiControl = false;
    protected boolean singlePlayerOnly = false;
    protected boolean serverOrSinglePlayer = false;

    public RegistrationBuilder(T option, Function<? super RegistrationBuilder<T>, T> onCommit) {
      this.option = option;
      this.onCommit = onCommit;
    }

    public RegistrationBuilder<T> clientOnly() {
      this.envType = Env.CLIENT;
      return this;
    }

    public RegistrationBuilder<T> serverOnly() {
      this.envType = Env.SERVER;
      return this;
    }

    public RegistrationBuilder<T> noGuiControl() {
      this.noGuiControl = true;
      return this;
    }

    public RegistrationBuilder<T> singlePlayerOnly() {
      this.envType = Env.CLIENT;
      this.singlePlayerOnly = true;
      return this;
    }

    public RegistrationBuilder<T> serverOrSinglePlayer() {
      this.serverOrSinglePlayer = true;
      return this;
    }

    public T commit() {
      return this.onCommit.apply(this);
    }
  }
}
