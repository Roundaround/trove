package me.roundaround.trove.event;

import net.minecraft.server.MinecraftServer;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

// Trove SPEC §5.1 (TR-024): coarse server-lifecycle event surface, the
// dedicated-server analog of {@link ClientLifecycle}. Loader-side glue invokes
// the dispatch* methods at the appropriate moments; consumer code only ever
// interacts with subscribe*. Added for the game-test harness, whose headless
// server runner needs a "server is up, a level exists" signal to start running
// @ServerGameTest holders, but it's a general-purpose surface.
public final class ServerLifecycle {
    private static final List<Consumer<MinecraftServer>> STARTED_LISTENERS = new CopyOnWriteArrayList<>();
    private static final List<Consumer<MinecraftServer>> STOPPING_LISTENERS = new CopyOnWriteArrayList<>();

    private ServerLifecycle() {
    }

    public static Subscription onServerStarted(Consumer<MinecraftServer> callback) {
        STARTED_LISTENERS.add(callback);
        return () -> STARTED_LISTENERS.remove(callback);
    }

    public static Subscription onServerStopping(Consumer<MinecraftServer> callback) {
        STOPPING_LISTENERS.add(callback);
        return () -> STOPPING_LISTENERS.remove(callback);
    }

    public static void dispatchServerStarted(MinecraftServer server) {
        for (Consumer<MinecraftServer> listener : STARTED_LISTENERS) {
            listener.accept(server);
        }
    }

    public static void dispatchServerStopping(MinecraftServer server) {
        for (Consumer<MinecraftServer> listener : STOPPING_LISTENERS) {
            listener.accept(server);
        }
    }
}
