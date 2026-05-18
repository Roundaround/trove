package me.roundaround.trove.config.manage.store;

import me.roundaround.trove.util.PathAccessor;

import java.nio.file.Path;

public interface GameScopedFileStore extends FileBackedConfigStore {
  @Override
  default Path getConfigDirectory() {
    return PathAccessor.get().getConfigDir();
  }
}
