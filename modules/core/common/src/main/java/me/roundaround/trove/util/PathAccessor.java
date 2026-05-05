package me.roundaround.trove.util;

import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;

// Trove SPEC §5.1: loader-neutral abstraction over the runtime's game-dir /
// config-dir resolution. Implementation provided per loader and registered
// at loader bootstrap via PathAccessor.bootstrap(impl). Consumer mods never
// call bootstrap directly.
public interface PathAccessor {
    Path getGameDir();

    Path getConfigDir();

    default Path getModDir(String modId) {
        return this.getGameDir().resolve(modId);
    }

    @Nullable
    default Path getModConfigDir(String modId) {
        Path dir = this.getConfigDir();
        return dir == null ? null : dir.resolve(modId);
    }

    default Path getModConfigFile(String modId, ConfigFormat format) {
        return this.getModConfigFile(modId, format, false);
    }

    default Path getModConfigFile(String modId, ConfigFormat format, boolean directory) {
        Path dir = this.getConfigDir();
        if (directory) {
            dir = dir.resolve(modId);
        }
        return getConfigFile(dir, modId, format);
    }

    boolean isWorldDirAccessible();

    @Nullable
    Path getWorldDir();

    @Nullable
    default Path getPerWorldModDir(String modId) {
        Path dir = this.getWorldDir();
        return dir == null ? null : dir.resolve(modId);
    }

    @Nullable
    default Path getPerWorldConfigDir() {
        Path dir = this.getWorldDir();
        return dir == null ? null : dir.resolve("config");
    }

    @Nullable
    default Path getPerWorldModConfigDir(String modId) {
        Path dir = this.getPerWorldConfigDir();
        return dir == null ? null : dir.resolve(modId);
    }

    @Nullable
    default Path getPerWorldModConfigFile(String modId, ConfigFormat format) {
        return this.getPerWorldModConfigFile(modId, format, false);
    }

    @Nullable
    default Path getPerWorldModConfigFile(String modId, ConfigFormat format, boolean directory) {
        Path dir = this.getPerWorldConfigDir();
        if (dir == null) {
            return null;
        }
        if (directory) {
            dir = dir.resolve(modId);
        }
        return getConfigFile(dir, modId, format);
    }

    @Nullable
    static Path getConfigFile(@Nullable Path configDir, String modId, ConfigFormat format) {
        return configDir == null ? null : configDir.resolve(modId + format.getFileExtension());
    }

    static PathAccessor get() {
        PathAccessor impl = Holder.INSTANCE;
        if (impl == null) {
            throw new IllegalStateException(
                    "PathAccessor.get() called before PathAccessor.bootstrap(...). "
                            + "The loader-side core module is responsible for bootstrap.");
        }
        return impl;
    }

    static void bootstrap(PathAccessor impl) {
        Holder.INSTANCE = impl;
    }

    final class Holder {
        @Nullable
        static volatile PathAccessor INSTANCE;

        private Holder() {
        }
    }

    enum ConfigFormat {
        TOML, JSON, YAML, PROPERTIES, INI;

        public String getFileExtension() {
            return "." + this.name().toLowerCase();
        }
    }
}
