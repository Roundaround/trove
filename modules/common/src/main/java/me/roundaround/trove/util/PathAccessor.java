package me.roundaround.trove.util;

import me.roundaround.trove.event.Subscription;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

// Loader-neutral abstraction over the runtime's game-dir /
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

    // Called by Trove's own mixin when a world's storage is opened, before its data packs load; consumers
    // should not call it. Loaders attach the world directory here so it is known from the first load.
    default void onWorldSessionCreating(LevelStorageSource.LevelStorageAccess session) {
    }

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

    // Loader-neutral world-dir lifecycle event surface. Per-loader bootstrap
    // calls dispatchWorldDirAttached() once worldDirectory is populated and
    // dispatchWorldDirDetached() when it's cleared. Config-side stores
    // (e.g. WorldScopedFileStore) subscribe via onWorldDir* and never need
    // to reach into Fabric's ServerLifecycleEvents or NeoForge's
    // ServerAboutToStartEvent / ServerStoppedEvent directly.
    static Subscription onWorldDirAttached(Runnable callback) {
        Holder.WORLD_DIR_ATTACHED_LISTENERS.add(callback);
        return () -> Holder.WORLD_DIR_ATTACHED_LISTENERS.remove(callback);
    }

    static Subscription onWorldDirDetached(Runnable callback) {
        Holder.WORLD_DIR_DETACHED_LISTENERS.add(callback);
        return () -> Holder.WORLD_DIR_DETACHED_LISTENERS.remove(callback);
    }

    static void dispatchWorldDirAttached() {
        for (Runnable r : Holder.WORLD_DIR_ATTACHED_LISTENERS) {
            r.run();
        }
    }

    static void dispatchWorldDirDetached() {
        for (Runnable r : Holder.WORLD_DIR_DETACHED_LISTENERS) {
            r.run();
        }
    }

    final class Holder {
        @Nullable
        static volatile PathAccessor INSTANCE;

        static final List<Runnable> WORLD_DIR_ATTACHED_LISTENERS = new CopyOnWriteArrayList<>();
        static final List<Runnable> WORLD_DIR_DETACHED_LISTENERS = new CopyOnWriteArrayList<>();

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
