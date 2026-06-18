package me.roundaround.trove.gametest;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * The driver a {@link ServerTest} receives — the headless dedicated-server mirror
 * of {@link ClientTestContext}. The test body runs on a dedicated test thread;
 * every method here that touches game state hops onto the server thread (via
 * {@code MinecraftServer#execute}) and blocks until it completes, so the test
 * reads as synchronous code while really driving the live tick loop.
 *
 * <p>Phase 1 surface: server-thread access ({@link #runOnServer} /
 * {@link #computeOnServer}), tick waits, command execution, and the client-class
 * leak assertions ({@link #assertNoClientClassesLoaded}) the smoke test needs.
 * The full behaviour driver (mock players, level mutation, inventory/stat
 * helpers) lands with the {@code @ServerGameTest} behaviour suite (TR-025).
 */
public final class ServerTestContext {
    private final MinecraftServer server;
    private final int timeoutSeconds;
    private final List<Runnable> cleanups = new ArrayList<>();

    ServerTestContext(MinecraftServer server, int timeoutSeconds) {
        this.server = server;
        this.timeoutSeconds = timeoutSeconds;
    }

    /** The live dedicated server. Safe to read identity off-thread; gate any mutation behind {@link #runOnServer}. */
    public MinecraftServer server() {
        return server;
    }

    /** The default (overworld) level. */
    public ServerLevel overworld() {
        return server.overworld();
    }

    /** Run {@code action} on the server thread and block until it completes. */
    public void runOnServer(Consumer<MinecraftServer> action) {
        CompletableFuture<Void> future = new CompletableFuture<>();
        server.execute(() -> {
            try {
                action.accept(server);
                future.complete(null);
            } catch (Throwable t) {
                future.completeExceptionally(t);
            }
        });
        try {
            future.get(30, TimeUnit.SECONDS);
        } catch (Exception e) {
            Throwable cause = e.getCause() != null ? e.getCause() : e;
            throw new GameTestAssertionException("runOnServer failed: " + cause, cause);
        }
    }

    /** Compute a value on the server thread and block until it is ready. */
    public <T> T computeOnServer(Function<MinecraftServer, T> fn) {
        Object[] box = new Object[1];
        runOnServer(server -> box[0] = fn.apply(server));
        @SuppressWarnings("unchecked")
        T result = (T) box[0];
        return result;
    }

    /** Wait one server tick. */
    public void waitTick() {
        waitTicks(1);
    }

    /** Block the test thread until the server has advanced {@code ticks} ticks. */
    public void waitTicks(int ticks) {
        int start = computeOnServer(MinecraftServer::getTickCount);
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(Math.max(1, timeoutSeconds));
        while (computeOnServer(MinecraftServer::getTickCount) - start < ticks) {
            if (System.nanoTime() > deadline) {
                throw new GameTestAssertionException(
                        "waitTicks(" + ticks + ") timed out after " + timeoutSeconds + "s");
            }
            sleep(5);
        }
    }

    /** Run a server command (no leading slash) on the server thread. */
    public void runCommand(String command) {
        runOnServer(server -> server.getCommands()
                .performPrefixedCommand(server.createCommandSourceStack(), command));
    }

    /**
     * Fail the test if any Minecraft client class has been pulled into this server
     * JVM — the core smoke assertion. Uses {@code findLoadedClass} introspection
     * when the JVM permits it (the strong "was it actually loaded" signal) and
     * always also verifies no client class is even loadable, which is definitive on
     * a client-stripped dedicated server. See {@link ClientClassProbe}.
     */
    public void assertNoClientClassesLoaded() {
        List<String> loaded = ClientClassProbe.loadedClientClasses();
        if (loaded != null && !loaded.isEmpty()) {
            throw new GameTestAssertionException(
                    "client classes were loaded on the dedicated server: " + String.join(", ", loaded));
        }
        // Definitive on a client-stripped dedicated server (every loader provisions
        // one): a client class that is even loadable here was wrongly dragged onto
        // the server. Stands on its own when loaded-class introspection is blocked
        // (the module system denies it on NeoForge/Forge).
        List<String> present = ClientClassProbe.presentClientClasses();
        if (!present.isEmpty()) {
            throw new GameTestAssertionException(
                    "client classes are present on the dedicated server classpath (it should be client-stripped): "
                            + String.join(", ", present));
        }
    }

    /** Register a teardown the runner invokes after the test (pass or fail). */
    public void onCleanup(Runnable cleanup) {
        cleanups.add(cleanup);
    }

    /** Run and clear the registered teardowns. Best-effort: a throwing cleanup is logged, not propagated. */
    void runCleanups() {
        for (Runnable cleanup : cleanups) {
            try {
                cleanup.run();
            } catch (RuntimeException e) {
                System.err.println("[trove-gametest] server test cleanup failed: " + e);
            }
        }
        cleanups.clear();
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new GameTestAssertionException("interrupted while waiting on the server");
        }
    }
}
