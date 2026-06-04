package me.roundaround.trove.gametest;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.nio.file.Path;

/**
 * Runs the discovered {@link ClientGameTest} classes on a dedicated test thread.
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

        // Let the client settle onto the title screen before driving anything.
        try {
            context.waitFor(mc -> mc.screen != null || mc.level != null, 20 * 60);
        } catch (RuntimeException e) {
            System.err.println("[trove-gametest] client never reached a screen: " + e);
        }

        for (String fqn : settings.tests) {
            long start = monotonicMs();
            System.out.println("[trove-gametest] >>> " + fqn);
            try {
                ClientGameTest test = instantiate(fqn);
                test.runTest(context);
                report.pass(fqn, monotonicMs() - start);
                System.out.println("[trove-gametest] PASS " + fqn);
            } catch (Throwable t) {
                report.fail(fqn, monotonicMs() - start, t);
                System.out.println("[trove-gametest] FAIL " + fqn + " : " + t);
                t.printStackTrace();
                // Best-effort recovery: drop back to the title screen so the
                // next test isn't poisoned by a half-driven world.
                recover(context);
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

    private static ClientGameTest instantiate(String fqn) throws ReflectiveOperationException {
        Class<?> clazz = Class.forName(fqn);
        Object instance = clazz.getDeclaredConstructor().newInstance();
        if (!(instance instanceof ClientGameTest test)) {
            throw new GameTestAssertionException(fqn + " is @ClientGameTest but does not implement "
                    + ClientGameTest.class.getName());
        }
        return test;
    }

    private static void recover(ClientTestContext context) {
        try {
            context.runOnClient(mc -> {
                if (mc.level != null) {
                    mc.level.disconnect(Component.literal("trove-gametest: recover"));
                }
            });
            context.waitTicks(20);
        } catch (RuntimeException ignored) {
            // already failing; don't mask the original error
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
