package me.roundaround.trove.gametest;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.stats.Stat;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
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
    private final List<ServerPlayer> spawnedPlayers = new ArrayList<>();
    private ServerPlayer primaryPlayer;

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

    /** Run a server command (no leading slash) on the server thread, as the server console. */
    public void runCommand(String command) {
        runOnServer(server -> server.getCommands()
                .performPrefixedCommand(server.createCommandSourceStack(), command));
    }

    // ------------------------------------------------------------------
    // Mock player + behaviour driver (headless dedicated server)
    // ------------------------------------------------------------------

    /**
     * The primary mock player, spawned on first use. Most behaviour helpers
     * ({@link #runPlayerCommand}, {@link #getStat}) act on this player.
     */
    public ServerPlayer player() {
        if (primaryPlayer == null) {
            primaryPlayer = spawnPlayer();
        }
        return primaryPlayer;
    }

    /**
     * Spawn and place a fresh survival mock {@link ServerPlayer} — a subject for
     * server-side state that you manipulate directly ({@code setHealth},
     * {@code awardStat}, inventory) and read back. Mirrors vanilla
     * {@code GameTestHelper.makeMockServerPlayerInLevel} (a real {@link ServerPlayer}
     * on an {@link EmbeddedChannel} connection placed through the player list).
     * Removed automatically at test teardown.
     *
     * <p>Note: a mock player has no real connection, so it does <em>not</em> take
     * combat damage and command selectors ({@code @s}/{@code @p}) don't target it.
     * Gameplay mechanics that need a fully-wired player belong in the client /
     * integration path (a real player connected to the server); use this for
     * server-state, registration, and saved-data behaviour.
     */
    public ServerPlayer spawnPlayer() {
        ServerPlayer player = computeOnServer(server -> {
            ServerLevel level = server.overworld();
            CommonListenerCookie cookie = CommonListenerCookie.createInitial(
                    new GameProfile(UUID.randomUUID(), "test-player-" + spawnedPlayers.size()), false);
            ServerPlayer p = new ServerPlayer(server, level, cookie.gameProfile(), cookie.clientInformation());
            Connection connection = new Connection(PacketFlow.SERVERBOUND);
            new EmbeddedChannel(connection);
            server.getPlayerList().placeNewPlayer(connection, p, cookie);
            // Properly enter survival (updates the damage-immunity abilities, not
            // just the reported mode) and start at full health so damage-driven
            // gameplay stats behave like a real player.
            p.setGameMode(GameType.SURVIVAL);
            p.setHealth(p.getMaxHealth());
            return p;
        });
        spawnedPlayers.add(player);
        return player;
    }

    /** Set a block in the overworld. */
    public void setBlock(BlockPos pos, Block block) {
        runOnServer(server -> server.overworld().setBlockAndUpdate(pos, block.defaultBlockState()));
    }

    /** {@link #player()}'s current health. */
    public float getHealth() {
        ServerPlayer player = player();
        return computeOnServer(server -> player.getHealth());
    }

    /** The current value of {@code stat} on {@link #player()}'s authoritative server-side counter. */
    public int getStat(Stat<?> stat) {
        ServerPlayer player = player();
        return computeOnServer(server -> player.getStats().getValue(stat));
    }

    /** Assert {@code stat} on {@link #player()} is exactly {@code expected}. */
    public void assertStat(Stat<?> stat, int expected) {
        int actual = getStat(stat);
        if (actual != expected) {
            throw new GameTestAssertionException(
                    "stat " + stat.getValue() + " expected " + expected + " but was " + actual);
        }
    }

    /** Assert {@code stat} on {@link #player()} is at least {@code min}. */
    public void assertStatAtLeast(Stat<?> stat, int min) {
        int actual = getStat(stat);
        if (actual < min) {
            throw new GameTestAssertionException(
                    "stat " + stat.getValue() + " expected >= " + min + " but was " + actual);
        }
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
        removeSpawnedPlayers();
    }

    /** Drop the mock players this test spawned so the next test starts clean. */
    private void removeSpawnedPlayers() {
        if (spawnedPlayers.isEmpty()) {
            return;
        }
        List<ServerPlayer> players = new ArrayList<>(spawnedPlayers);
        spawnedPlayers.clear();
        primaryPlayer = null;
        try {
            runOnServer(server -> {
                for (ServerPlayer player : players) {
                    server.getPlayerList().remove(player);
                }
            });
        } catch (RuntimeException e) {
            System.err.println("[trove-gametest] could not remove mock players: " + e);
        }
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
