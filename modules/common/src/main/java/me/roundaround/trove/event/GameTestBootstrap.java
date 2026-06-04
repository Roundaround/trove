package me.roundaround.trove.event;

// Trove SPEC §5.1 (TR-024): the loader-neutral handoff from trove-core's
// per-loader bootstrap into the (optional, gametest-scope) trove-gametest
// runtime. trove-core calls {@link #maybeStart()} unconditionally at the end of
// its bootstrap on every loader; it is a no-op unless the test launch set
// {@code -Dtrove.gametest.run=true} (Allay's GameTestConfigurator does this for
// runClientTest / runGameTest). When set, it reflectively starts the
// trove-gametest launcher.
//
// Reflective on purpose: trove-gametest is a gametest-scope dependency that is
// NOT on the production classpath, so trove-core (which IS shipped) cannot
// reference it directly. On Fabric / NeoForge dev launches the unrelocated
// libBundle jars put trove-core + trove-gametest in the same (unrelocated)
// namespace, so the reflective lookup resolves; the production path never sets
// the system property, so this stays entirely inert.
public final class GameTestBootstrap {
    private static final String RUN_PROPERTY = "trove.gametest.run";
    private static final String LAUNCHER_CLASS = "me.roundaround.trove.gametest.GameTestLauncher";

    private static volatile boolean started;

    private GameTestBootstrap() {
    }

    /**
     * If {@code -Dtrove.gametest.run=true} is set and trove-gametest is on the
     * classpath, reflectively invoke its launcher's static {@code bootstrap()}.
     * Idempotent — only the first call per JVM takes effect (trove-core's
     * bootstrap can run once per consumer mod bundling Trove).
     */
    public static void maybeStart() {
        if (started || !"true".equals(System.getProperty(RUN_PROPERTY))) {
            return;
        }
        started = true;
        try {
            Class<?> launcher = Class.forName(LAUNCHER_CLASS);
            launcher.getMethod("bootstrap").invoke(null);
        } catch (ClassNotFoundException e) {
            System.err.println("[trove-gametest] " + RUN_PROPERTY + " is set but trove-gametest is "
                    + "not on the classpath (declare it on gametestImplementation); skipping test run.");
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException("trove-gametest launcher bootstrap failed", e);
        }
    }
}
