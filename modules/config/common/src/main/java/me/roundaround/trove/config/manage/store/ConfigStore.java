package me.roundaround.trove.config.manage.store;

import me.roundaround.trove.config.io.ConfigDoc;
import me.roundaround.trove.config.option.ConfigOption;

import java.util.Collection;
import java.util.function.Consumer;

public interface ConfigStore {
  String getModId();

  int getVersion();

  Collection<ConfigOption<?>> getAll();

  void setStoreSuppliedVersion(int version);

  int getStoreSuppliedVersion();

  void readFromStore();

  void writeToStore();

  void clear();

  boolean isInitialized();

  default boolean isReady() {
    return this.isInitialized();
  }

  default boolean isDirty() {
    return this.getVersion() != this.getStoreSuppliedVersion() ||
        this.getAll().stream().anyMatch(ConfigOption::isDirty);
  }

  default void initializeStore() {
    this.syncWithStore();
  }

  default void syncWithStore() {
    this.setStoreSuppliedVersion(-1);
    this.readFromStore();
    this.writeToStore();
    this.refresh();
  }

  default void forEach(Consumer<ConfigOption<?>> consumer) {
    this.getAll().forEach(consumer);
  }

  default void refresh() {
    this.getAll().forEach(ConfigOption::update);
  }

  default boolean performConfigUpdate(int versionSnapshot, ConfigDoc inMemoryConfigSnapshot) {
    return false;
  }
}
