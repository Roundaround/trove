package me.roundaround.trove.gametest;

import net.minecraft.server.MinecraftServer;

import java.nio.file.Path;

/**
 * Headless runner for {@link ServerTest} holders ({@code @ServerGameTest}). The
 * server-side mirror of {@link ClientTestRunner}: armed by {@link GameTestLauncher}
 * on {@code ServerLifecycle.onServerStarted}, it hands straight off to a daemon
 * test thread (so the server-started signal — which fires on the server thread —
 * is never blocked), runs each discovered holder, accumulates a {@link TestReport},
 * and {@code halt}s the JVM with a pass/fail exit code Gradle reads.
 *
 * <p>Each game-state action a test takes hops back onto the server thread via
 * {@link ServerTestContext}. Like the client runner it pre-writes a failure
 * sentinel so a hang / crash before the final write fails the build rather than
 * reading back as an empty (falsely green) report.
 *
 * <p>This replaces the former stub, which reflectively poked vanilla's
 * since-removed method-level {@code @GameTest} registry and always exited 0 — so
 * a red server test could never fail the build.
 */
final class ServerTestRunner {
    private static volatile boolean started;

    private ServerTestRunner() {
    }

    static void run(MinecraftServer server, GameTestLauncher.Settings settings) {
        if (started) {
            return;
        }
        started = true;
        Thread thread = new Thread(() -> execute(server, settings), "trove-gametest-server");
        thread.setDaemon(true);
        thread.start();
    }

    /**
     * Clean no-op exit when {@code @ServerGameTest}s are scheduled but the mod under
     * test isn't loaded on this dedicated server — its relocated trove-common
     * ({@code ServerLifecycle}) is absent, the canonical case being a client-only
     * Fabric mod (Fabric doesn't load it server-side, so there is genuinely nothing
     * server-side to smoke-test). Records each scheduled test as skipped and halts
     * with exit 0 so the run reports success instead of the {@link NoClassDefFoundError}
     * crashing server startup. Called by {@link GameTestLauncher} at bootstrap, before
     * the server is up — no {@link MinecraftServer} to drive, so this writes directly.
     */
    static void reportModAbsentFromServer(GameTestLauncher.Settings settings) {
        TestReport report = new TestReport("trove.gametest.server");
        for (String fqn : settings.tests) {
            report.skip(fqn, "mod under test is not loaded on the dedicated server "
                    + "(client-only) — no server-side code to smoke-test");
            System.out.println("[trove-gametest] SKIP " + fqn
                    + " (mod not loaded on the dedicated server — client-only)");
        }
        report.write(Path.of(settings.reportDir));
        System.out.println("[trove-gametest] done: " + settings.tests.size()
                + " skipped (mod not loaded server-side)");
        Runtime.getRuntime().halt(0);
    }

    private static void execute(MinecraftServer server, GameTestLauncher.Settings settings) {
        ServerTestContext context = new ServerTestContext(server, settings.timeoutSeconds);
        TestReport report = new TestReport("trove.gametest.server");

        // Same defensive sentinel as the client runner: a single pre-written failure
        // that the clean-finish write below overwrites. If the run instead hangs or
        // crashes (the test thread is a daemon, abandoned when the server is killed),
        // this survives so Allay fails the build instead of reading an empty report
        // dir as "0 tests -> BUILD SUCCESSFUL".
        writeIncompleteSentinel(settings.reportDir);

        // Let the server settle past its first ticks before driving anything.
        try {
            context.waitTicks(2);
        } catch (RuntimeException e) {
            System.err.println("[trove-gametest] server never advanced its first ticks: " + e);
        }

        for (String fqn : settings.tests) {
            long start = monotonicMs();
            System.out.println("[trove-gametest] >>> " + fqn);
            try {
                ServerTest test = instantiate(fqn);
                test.runTest(context);
                report.pass(fqn, monotonicMs() - start);
                System.out.println("[trove-gametest] PASS " + fqn);
            } catch (Throwable t) {
                report.fail(fqn, monotonicMs() - start, t);
                System.out.println("[trove-gametest] FAIL " + fqn + " : " + t);
                t.printStackTrace();
            } finally {
                context.runCleanups();
            }
        }

        report.write(Path.of(settings.reportDir));
        int failures = report.failureCount();
        System.out.println("[trove-gametest] done: " + (settings.tests.size() - failures) + " passed, "
                + failures + " failed");

        if (settings.exitWhenDone) {
            shutdown(server, failures == 0 ? 0 : 1);
        }
    }

    private static void writeIncompleteSentinel(String reportDir) {
        TestReport sentinel = new TestReport("trove.gametest.server");
        sentinel.fail("harness-did-not-complete", 0L, new GameTestAssertionException(
                "server game-test run did not finish (hang, crash, or external timeout before the "
                        + "report was written) — overwritten with real results on a clean run"));
        sentinel.write(Path.of(reportDir));
    }

    private static ServerTest instantiate(String fqn) throws ReflectiveOperationException {
        Class<?> clazz = Class.forName(fqn);
        Object instance = clazz.getDeclaredConstructor().newInstance();
        if (!(instance instanceof ServerTest test)) {
            throw new GameTestAssertionException(fqn + " is @ServerGameTest but does not implement "
                    + ServerTest.class.getName());
        }
        return test;
    }

    private static void shutdown(MinecraftServer server, int code) {
        try {
            server.execute(() -> server.halt(false));
        } catch (Throwable ignored) {
            // fall through to halt
        }
        // Deterministic exit code for Gradle's JavaExec (non-zero fails the build).
        Runtime.getRuntime().halt(code);
    }

    private static long monotonicMs() {
        return System.nanoTime() / 1_000_000L;
    }
}
