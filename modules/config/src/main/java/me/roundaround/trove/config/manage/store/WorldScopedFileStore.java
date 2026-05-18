package me.roundaround.trove.config.manage.store;

import me.roundaround.trove.util.PathAccessor;

import java.nio.file.Path;

public interface WorldScopedFileStore extends FileBackedConfigStore {
  @Override
  default boolean isReady() {
    return FileBackedConfigStore.super.isReady() && PathAccessor.get().isWorldDirAccessible();
  }

  @Override
  default void initializeStore() {
    PathAccessor.onWorldDirAttached(this::syncWithStore);
    PathAccessor.onWorldDirDetached(this::clear);
  }

  @Override
  default Path getConfigDirectory() {
    return PathAccessor.get().getPerWorldConfigDir();
  }
}
