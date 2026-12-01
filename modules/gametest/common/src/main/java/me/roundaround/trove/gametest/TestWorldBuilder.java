package me.roundaround.trove.gametest;

import net.minecraft.client.server.IntegratedServer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Fluent entry to a throwaway single-player test world. Obtained from
 * {@link ClientTestContext#worldBuilder()}.
 *
 * <p>{@link #create()} brings the world up itself — it drives the same
 * {@code WorldOpenFlows#createFreshLevel} flow the vanilla "Create New World"
 * button uses to generate a fresh, flat, cheats-enabled single-player world
 * headlessly (so the harness is hermetic: no maintainer-seeded {@code run/saves/}
 * world and no quick-play launch arg are required). If the launch somehow already
 * brought a world up, that one is reused instead. The builder then waits for the
 * world to finish loading, applies the requested game mode / time / cheats
 * through commands, and hands back a {@link ClientWorld}.
 */
public final class TestWorldBuilder {
    /**
     * Folder-name prefix for every world this harness creates. The runner sweeps
     * {@code <saves>/<this prefix>*} between tests so the throwaway worlds don't
     * pile up — keep it in sync there ({@code ClientTestRunner#purgeTestWorlds}).
     */
    static final String LEVEL_NAME_PREFIX = "trove-gametest-";

    /** Per-creation sequence, combined with a wall-clock stamp for a collision-free level folder name. */
    private static final AtomicInteger WORLD_SEQ = new AtomicInteger();

    private final ClientTestContext context;

    private String gameMode = "creative";
    private boolean keepInventory = true;
    private boolean stopTime = true;
    private boolean clearWeather = true;
    private int loadTimeoutTicks = 20 * 60;
    private String levelNamePrefix = LEVEL_NAME_PREFIX;

    TestWorldBuilder(ClientTestContext context) {
        this.context = context;
    }

    public TestWorldBuilder creative() {
        this.gameMode = "creative";
        return this;
    }

    public TestWorldBuilder survival() {
        this.gameMode = "survival";
        return this;
    }

    public TestWorldBuilder gameMode(String mode) {
        this.gameMode = mode;
        return this;
    }

    public TestWorldBuilder keepInventory(boolean value) {
        this.keepInventory = value;
        return this;
    }

    /** Freeze the daylight cycle at noon so lighting / mob spawns are deterministic. */
    public TestWorldBuilder stopTime(boolean value) {
        this.stopTime = value;
        return this;
    }

    public TestWorldBuilder clearWeather(boolean value) {
        this.clearWeather = value;
        return this;
    }

    public TestWorldBuilder loadTimeoutTicks(int ticks) {
        this.loadTimeoutTicks = ticks;
        return this;
    }

    /**
     * Folder-name prefix for the created world. The runner sweeps only the default
     * {@code trove-gametest-} prefix, so worlds under any other prefix survive between runs.
     */
    public TestWorldBuilder levelNamePrefix(String prefix) {
        this.levelNamePrefix = prefix;
        return this;
    }

    /**
     * Create (or reuse) a fresh single-player world, wait for it to finish
     * loading (level + player + integrated server present), apply the configured
     * rules via commands, then return the in-world driver. Fails the test if no
     * world loads within the timeout.
     */
    public ClientWorld create() {
        // The runClientGameTests launch boots only to the title screen, so bring a
        // world up ourselves (unless one is already loaded) via the same flow the
        // "Create New World" button uses.
        boolean worldLoaded = context.computeOnClient(mc ->
                mc.level != null && mc.getSingleplayerServer() != null);
        if (!worldLoaded) {
            createFreshWorld();
        }

        // Wait for BOTH sides to be live, not just the client. createFreshLevel
        // returns once the integrated server is ready, but the player join then
        // completes asynchronously over the next few ticks (doWorldLoad only
        // *initiates* the memory-channel connection after the server is ready).
        // Gating on mc.player alone (client side) therefore raced ahead of the
        // server-side join: a test that immediately touched the authoritative
        // player (getStat / runOnServerPlayer -> firstPlayer) intermittently hit
        // "no players on the integrated server". Require the server to report
        // ready with the player actually placed in its player list.
        context.waitFor(mc -> {
            if (mc.level == null || mc.player == null) {
                return false;
            }
            IntegratedServer server = mc.getSingleplayerServer();
            return server != null
                    && server.isReady()
                    && !server.getPlayerList().getPlayers().isEmpty();
        }, loadTimeoutTicks);
        // Let the spawn chunks settle so look/move/mine act on real geometry.
        context.waitTicks(20);

        // MC 26.1 renamed the game rules to snake_case identifiers
        // (doDaylightCycle -> advance_time, doMobSpawning -> spawn_mobs,
        // keepInventory -> keep_inventory); the old camelCase names error with
        // "Incorrect argument for command".
        ClientWorld world = new ClientWorld(context);
        if (stopTime) {
            world.runCommand("gamerule advance_time false");
            world.runCommand("time set noon");
        }
        if (clearWeather) {
            world.runCommand("weather clear 1000000");
        }
        world.runCommand("gamerule spawn_mobs false");
        world.runCommand("gamerule keep_inventory " + keepInventory);
        world.runCommand("gamemode " + gameMode);
        context.waitTicks(2);
        return world;
    }

    /**
     * Create and join a fresh, flat, cheats-enabled single-player world
     * headlessly, driving the same
     * {@link net.minecraft.client.gui.screens.worldselection.WorldOpenFlows#createFreshLevel}
     * call the vanilla "Create New World" button makes. Runs on the render
     * thread and returns as soon as world creation is kicked off; {@link #create()}'s
     * {@code waitFor} then blocks until the world is actually loaded.
     *
     * <p>Flat preset with a fixed seed for determinism; {@code allowCommands}
     * (cheats) is enabled because every {@link ClientWorld} action runs through
     * {@code /} commands. The level folder name carries a wall-clock stamp + a
     * sequence so repeated runs never collide on an existing save (the {@code run/}
     * dir is throwaway).
     */
    private void createFreshWorld() {
        GameType type = "creative".equals(gameMode) ? GameType.CREATIVE : GameType.SURVIVAL;
        String levelName = levelNamePrefix + System.currentTimeMillis()
                + "-" + WORLD_SEQ.incrementAndGet();
        context.runOnClient(mc -> {
            LevelSettings settings = new LevelSettings(
                    levelName,
                    type,
                    new LevelSettings.DifficultySettings(Difficulty.NORMAL, false, false),
                    true,
                    WorldDataConfiguration.DEFAULT);
            WorldOptions options = new WorldOptions(0L, false, false);
            // MC 26.2 dropped WorldPresets.createFlatWorldDimensions; createTestWorldDimensions
            // is the test-oriented flat successor.
            mc.createWorldOpenFlows().createFreshLevel(
                    levelName, settings, options, WorldPresets::createTestWorldDimensions, mc.gui.screen());
        });
    }
}
