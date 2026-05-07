package me.roundaround.trove.fabric.util;

import me.roundaround.trove.util.PathAccessor;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;

// Trove SPEC §5.1: Fabric-side PathAccessor. Resolves game / config dirs
// via FabricLoader and tracks the world directory across server lifecycle
// events. Registered with PathAccessor.bootstrap(...) by
// TroveFabricEntrypoint at mod init.
public final class FabricPathAccessor implements PathAccessor {
    @Nullable
    private volatile Path worldDirectory;

    public FabricPathAccessor() {
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            this.worldDirectory = null;
            PathAccessor.dispatchWorldDirDetached();
        });
    }

    public void onWorldSessionCreating(LevelStorageSource.LevelStorageAccess session) {
        this.worldDirectory = session.getLevelDirectory().path();
        PathAccessor.dispatchWorldDirAttached();
    }

    @Override
    public Path getGameDir() {
        return FabricLoader.getInstance().getGameDir();
    }

    @Override
    public Path getConfigDir() {
        return FabricLoader.getInstance().getConfigDir();
    }

    @Override
    public boolean isWorldDirAccessible() {
        return this.worldDirectory != null;
    }

    @Nullable
    @Override
    public Path getWorldDir() {
        return this.worldDirectory;
    }
}
