package me.roundaround.trove.gametest;

import net.minecraft.client.Minecraft;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * Runs the discovered {@link ClientTest} classes on a dedicated test thread.
 * Armed by {@link GameTestLauncher} on {@code ClientLifecycle.onStart} (so it
 * fires once, on the render thread, when the client reaches the title screen);
 * it immediately hands off to a background thread so the render thread is never
 * blocked. Each action the test takes hops back onto the render thread via
 * {@link ClientTestContext}.
 */
final class ClientTestRunner {
    private static volatile boolean started;

    private ClientTestRunner() {
    }

    static void start(GameTestLauncher.Settings settings) {
        if (started) {
            return;
        }
        started = true;
        Thread thread = new Thread(() -> run(settings), "trove-gametest-client");
        thread.setDaemon(true);
        thread.start();
    }

    private static void run(GameTestLauncher.Settings settings) {
        ClientTestContext context = new ClientTestContext(settings.timeoutSeconds);
        context.attach();
        TestReport report = new TestReport("trove.gametest.client");

        // Defensive: pre-write a failure sentinel to the same report file the run overwrites
        // on a clean finish. If the run instead hangs, crashes, or is killed externally before
        // reaching report.write() below, this sentinel stays on disk, so the report dir is
        // non-empty and Allay fails the build. Without it, a stalled run — the test thread is a
        // daemon, so it's abandoned when the client is killed — leaves an empty report dir that
        // Allay reads back as "0 tests -> BUILD SUCCESSFUL", a false green.
        writeIncompleteSentinel(settings.reportDir);

        // Let the client settle onto the title screen before driving anything.
        try {
            context.waitFor(ClientTestRunner::isPastStartup, 20 * 60);
        } catch (RuntimeException e) {
            System.err.println("[trove-gametest] client never reached a screen: " + e);
        }

        // Sweep out any test worlds left behind by an earlier (possibly crashed)
        // run before we start creating more.
        purgeTestWorlds(context);

        // Keep the single-player server ticking even when the automated test window loses focus.
        // Otherwise pause-on-lost-focus opens the pause menu mid-test and freezes the integrated
        // server, so settle()/waitFor() (which wait on server ticks) time out — seen on loaders
        // with slower cold world-gen, where the window drops focus during the long load.
        context.runOnClient(mc -> mc.options.pauseOnLostFocus = false);

        for (String fqn : settings.tests) {
            long start = monotonicMs();
            System.out.println("[trove-gametest] >>> " + fqn);
            context.setCurrentTest(fqn);
            try {
                ClientTest test = instantiate(fqn);
                test.runTest(context);
                report.pass(fqn, monotonicMs() - start);
                System.out.println("[trove-gametest] PASS " + fqn);
            } catch (Throwable t) {
                report.fail(fqn, monotonicMs() - start, t);
                System.out.println("[trove-gametest] FAIL " + fqn + " : " + t);
                t.printStackTrace();
            } finally {
                // Always return to a known-clean baseline and delete the throwaway
                // world(s) this test created — regardless of pass, fail, or a throw
                // out of create() itself. This is what stops one bad test from
                // cascading into every test after it (the old recover() only ran
                // on failure, and only if the test had already acquired a world).
                cleanup(context);
                context.setCurrentTest(null);
            }
        }

        context.detach();
        report.write(Path.of(settings.reportDir));
        int failures = report.failureCount();
        System.out.println("[trove-gametest] done: " + (settings.tests.size() - failures) + " passed, "
                + failures + " failed");

        if (settings.exitWhenDone) {
            shutdown(failures == 0 ? 0 : 1);
        }
    }

    /**
     * Write a single-failure report up front, before any test runs, to the same file the final
     * {@link TestReport#write} overwrites. Guarantees the report dir is never empty: if the run
     * finishes normally the real results replace this; if it hangs / crashes / is killed before
     * the final write, this failure survives so the build fails instead of reading "0 tests" as
     * success. Same suite name as the live report so both target {@code TEST-trove.gametest.client.xml}.
     */
    private static void writeIncompleteSentinel(String reportDir) {
        TestReport sentinel = new TestReport("trove.gametest.client");
        sentinel.fail("harness-did-not-complete", 0L, new GameTestAssertionException(
                "client game-test run did not finish (hang, crash, or external timeout before the "
                        + "report was written) — overwritten with real results on a clean run"));
        sentinel.write(Path.of(reportDir));
    }

    /**
     * Run {@code tests} in the live session, the way the runner does but without a report file or a halt.
     * Each test gets the usual clean-up afterwards, except a failure with {@code stopOnFailure}, which
     * stops the run there and leaves the failing world open for inspection.
     */
    static List<TestOutcome> runInSession(ClientTestContext context, List<String> tests, boolean stopOnFailure) {
        List<TestOutcome> outcomes = new ArrayList<>();
        for (String fqn : tests) {
            long start = monotonicMs();
            context.setCurrentTest(fqn);
            boolean keepWorld = false;
            try {
                instantiate(fqn).runTest(context);
                outcomes.add(new TestOutcome(fqn, true, monotonicMs() - start, null));
            } catch (Throwable t) {
                outcomes.add(new TestOutcome(fqn, false, monotonicMs() - start, String.valueOf(t)));
                keepWorld = stopOnFailure;
            } finally {
                if (!keepWorld) {
                    cleanup(context);
                }
                context.setCurrentTest(null);
            }
            if (keepWorld) {
                break;
            }
        }
        return outcomes;
    }

    /**
     * The game is past its startup screens: 26.3 reports the client started while "Loading Minecraft" (a
     * GenericMessageScreen) is still up, then swaps in the title screen ~20 ticks later, closing whatever a
     * test opened in between.
     */
    static boolean isPastStartup(Minecraft mc) {
        return mc.level != null || (mc.gui.screen() != null
                && !(mc.gui.screen() instanceof net.minecraft.client.gui.screens.GenericMessageScreen)
                && mc.gui.overlay() == null);
    }

    private static ClientTest instantiate(String fqn) throws ReflectiveOperationException {
        Class<?> clazz = Class.forName(fqn);
        Object instance = clazz.getDeclaredConstructor().newInstance();
        if (!(instance instanceof ClientTest test)) {
            throw new GameTestAssertionException(fqn + " is @ClientTest but does not implement "
                    + ClientTest.class.getName());
        }
        return test;
    }

    /**
     * Reset to a clean baseline after a test: return to the title screen (which
     * synchronously halts the integrated server) and delete the throwaway world
     * this test created. Best-effort and never throws — a hiccup tearing one test
     * down must not abort the rest of the suite.
     */
    private static void cleanup(ClientTestContext context) {
        // Run any test-registered restores (config flags, etc.) before tearing the world down.
        context.runCleanups();
        try {
            context.returnToTitle();
        } catch (RuntimeException e) {
            System.err.println("[trove-gametest] cleanup: could not return to title: " + e);
        }
        purgeTestWorlds(context);
    }

    /**
     * Delete every {@code trove-gametest-*} save folder under the run directory's
     * saves dir. Each test creates a fresh world for isolation; without this they
     * pile up (hundreds over a full suite). Only safe with no world loaded —
     * callers run it at startup (title screen, before the first test) and after
     * each test's title-screen reset, so the integrated server has already
     * released its file handles. The startup pass also clears worlds orphaned by
     * an earlier crashed run.
     */
    private static void purgeTestWorlds(ClientTestContext context) {
        Path savesDir;
        try {
            savesDir = context.computeOnClient(mc -> mc.getLevelSource().getBaseDir());
        } catch (RuntimeException e) {
            return; // client unavailable; nothing we can clean
        }
        if (savesDir == null || !Files.isDirectory(savesDir)) {
            return;
        }
        try (Stream<Path> children = Files.list(savesDir)) {
            children
                    .filter(Files::isDirectory)
                    .filter(p -> p.getFileName().toString().startsWith(TestWorldBuilder.LEVEL_NAME_PREFIX))
                    .forEach(ClientTestRunner::deleteRecursively);
        } catch (IOException e) {
            System.err.println("[trove-gametest] could not enumerate saves for cleanup: " + e);
        }
    }

    private static void deleteRecursively(Path root) {
        try (Stream<Path> walk = Files.walk(root)) {
            // Deepest-first so directories are empty by the time we remove them.
            walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                    // best-effort: a leftover handle just means it sticks around
                }
            });
        } catch (IOException e) {
            System.err.println("[trove-gametest] could not delete test world " + root + ": " + e);
        }
    }

    private static void shutdown(int code) {
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null) {
                mc.execute(mc::stop);
            }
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
