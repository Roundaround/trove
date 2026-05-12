package me.roundaround.trove.forge.util;

import me.roundaround.trove.util.PathAccessor;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.fml.loading.FMLPaths;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;

// Trove SPEC §5.1: Forge-side PathAccessor — direct mirror of NeoForge's.
// Forge 26.1's FMLPaths surface (GAMEDIR / CONFIGDIR) matches NeoForge's;
// the world directory is tracked via lifecycle events delivered by
// ForgeEventBridge.
public final class ForgePathAccessor implements PathAccessor {
    @Nullable
    private volatile Path worldDirectory;

    public void onServerStarting(MinecraftServer server) {
        this.worldDirectory = server.getWorldPath(LevelResource.ROOT).toAbsolutePath();
        PathAccessor.dispatchWorldDirAttached();
    }

    public void onServerStopped() {
        this.worldDirectory = null;
        PathAccessor.dispatchWorldDirDetached();
    }

    @Override
    public Path getGameDir() {
        return FMLPaths.GAMEDIR.get();
    }

    @Override
    public Path getConfigDir() {
        return FMLPaths.CONFIGDIR.get();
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
