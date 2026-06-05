package me.roundaround.trove.gametest;

/**
 * Fluent entry to a throwaway single-player test world. Obtained from
 * {@link ClientTestContext#worldBuilder()}.
 *
 * <p>Version-stability note: rather than reproduce the (version-sensitive)
 * world-generation API, {@link #create()} expects the {@code runClientTest}
 * launch to bring the client up into a single-player world — Allay's dev-world
 * preparation plus a quick-play launch arg, or a maintainer-seeded {@code run/
 * saves/} world. The builder waits for that world to finish loading, then
 * applies the requested game mode / time / cheats through commands and hands
 * back a {@link ClientWorld}. (Programmatic fresh-world generation is tracked as
 * a follow-up; it would slot in behind this same API.)
 */
public final class TestWorldBuilder {
    private final ClientTestContext context;

    private String gameMode = "creative";
    private boolean keepInventory = true;
    private boolean stopTime = true;
    private boolean clearWeather = true;
    private int loadTimeoutTicks = 20 * 60;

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
     * Wait for the single-player world to finish loading (level + player +
     * integrated server present), apply the configured rules via commands, then
     * return the in-world driver. Fails the test if no world loads within the
     * timeout — see the class note on the dev-world expectation.
     */
    public ClientWorld create() {
        context.waitFor(mc -> mc.level != null
                && mc.player != null
                && mc.getSingleplayerServer() != null, loadTimeoutTicks);
        // Let the spawn chunks settle so look/move/mine act on real geometry.
        context.waitTicks(20);

        ClientWorld world = new ClientWorld(context);
        if (stopTime) {
            world.runCommand("gamerule doDaylightCycle false");
            world.runCommand("time set noon");
        }
        if (clearWeather) {
            world.runCommand("weather clear 1000000");
        }
        world.runCommand("gamerule doMobSpawning false");
        world.runCommand("gamerule keepInventory " + keepInventory);
        world.runCommand("gamemode " + gameMode);
        context.waitTicks(2);
        return world;
    }
}
