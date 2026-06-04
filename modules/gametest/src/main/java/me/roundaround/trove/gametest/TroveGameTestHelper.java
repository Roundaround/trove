package me.roundaround.trove.gametest;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stat;

/**
 * Convenience assertions for headless server {@code @ServerGameTest} holders.
 * A holder's methods receive vanilla's {@code GameTestHelper}; obtain a mock
 * server player from it (vanilla {@code GameTestHelper#makeMockServerPlayerInLevel()}
 * / {@code makeMockPlayer(...)} depending on MC version), trigger the behaviour
 * under test, then assert with these helpers. Kept deliberately minimal and
 * dependency-light (just {@code ServerPlayer} + {@code Stat}) so it compiles and
 * behaves identically across all three loaders.
 */
public final class TroveGameTestHelper {
    private TroveGameTestHelper() {
    }

    /** Current value of {@code stat} on {@code player}'s authoritative server-side counter. */
    public static int getStat(ServerPlayer player, Stat<?> stat) {
        return player.getStats().getValue(stat);
    }

    public static void assertStat(ServerPlayer player, Stat<?> stat, int expected) {
        int actual = getStat(player, stat);
        if (actual != expected) {
            throw new GameTestAssertionException(
                    "stat " + stat.getValue() + " expected " + expected + " but was " + actual);
        }
    }

    public static void assertStatAtLeast(ServerPlayer player, Stat<?> stat, int min) {
        int actual = getStat(player, stat);
        if (actual < min) {
            throw new GameTestAssertionException(
                    "stat " + stat.getValue() + " expected >= " + min + " but was " + actual);
        }
    }

    /** Run {@code action}, then assert {@code stat} rose by at least {@code delta}. */
    public static void assertStatIncreasesBy(ServerPlayer player, Stat<?> stat, int delta, Runnable action) {
        int before = getStat(player, stat);
        action.run();
        int after = getStat(player, stat);
        if (after - before < delta) {
            throw new GameTestAssertionException(
                    "stat " + stat.getValue() + " expected to increase by >= " + delta
                            + " but went " + before + " -> " + after);
        }
    }
}
