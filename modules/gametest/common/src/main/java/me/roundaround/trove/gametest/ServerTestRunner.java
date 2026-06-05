package me.roundaround.trove.gametest;

import net.minecraft.server.MinecraftServer;

/**
 * Headless server runner for {@code @ServerGameTest} holders. Armed by
 * {@link GameTestLauncher} on {@code ServerLifecycle.onServerStarted}.
 *
 * <p>It registers the discovered holders with vanilla's {@code GameTestRegistry}
 * and triggers a run through the vanilla {@code /test} command (so the actual
 * structure-block batching, ticking, and per-test pass/fail accounting are
 * vanilla's, not reimplemented). The registry hook is done reflectively because
 * the {@code net.minecraft.gametest.framework} registration entry point shifts
 * between MC snapshots; the command trigger uses the stable {@code Commands}
 * API. Structured JUnit-XML collection of vanilla's results is a follow-up
 * (TR-025) — today the per-test outcome shows in the server log, and the run
 * exits when the configured timeout elapses.
 */
final class ServerTestRunner {
    private static volatile boolean ran;

    private ServerTestRunner() {
    }

    static void run(MinecraftServer server, GameTestLauncher.Settings settings) {
        if (ran) {
            return;
        }
        ran = true;

        for (String fqn : settings.tests) {
            registerHolder(fqn);
        }

        server.execute(() -> {
            try {
                server.getCommands().performPrefixedCommand(
                        server.createCommandSourceStack(), "test runall");
            } catch (Throwable t) {
                System.err.println("[trove-gametest] could not trigger '/test runall': " + t);
            }
        });

        // The vanilla gametests run over server ticks; give them the configured
        // budget, then exit. (Structured pass/fail collection is TR-025.)
        Thread watcher = new Thread(() -> {
            try {
                Thread.sleep(Math.max(5, settings.timeoutSeconds) * 1000L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            System.out.println("[trove-gametest] server test window elapsed; see log for @GameTest results.");
            if (settings.exitWhenDone) {
                Runtime.getRuntime().halt(0);
            }
        }, "trove-gametest-server");
        watcher.setDaemon(true);
        watcher.start();
    }

    /**
     * Best-effort registration of a holder class with vanilla's gametest
     * registry. Reflective so the module compiles regardless of the exact
     * {@code GameTestRegistry} entry point in the targeted MC build; failures
     * are logged, not fatal (a mod that already auto-registers its holders, or a
     * renamed method, simply no-ops here).
     */
    private static void registerHolder(String fqn) {
        try {
            Class<?> holder = Class.forName(fqn);
            Class<?> registry = Class.forName("net.minecraft.gametest.framework.GameTestRegistry");
            try {
                registry.getMethod("register", Class.class).invoke(null, holder);
            } catch (NoSuchMethodException e) {
                // Older/newer signature: register(Class, String). Skip silently —
                // the holder may already be discovered by the loader's own scan.
                System.out.println("[trove-gametest] GameTestRegistry.register(Class) not present for "
                        + fqn + "; relying on loader auto-discovery.");
            }
        } catch (Throwable t) {
            System.err.println("[trove-gametest] could not register server gametest holder " + fqn + ": " + t);
        }
    }
}
