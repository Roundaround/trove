package me.roundaround.trove.gametest;

import me.roundaround.trove.event.ClientLifecycle;
import me.roundaround.trove.event.ServerLifecycle;

import java.util.ArrayList;
import java.util.List;

// TODO(TR-040): at the next Minecraft retarget (26.4?), move the harness out of me.roundaround.trove.gametest — it is outgrowing game tests (TR-038).
/**
 * Entry point called directly by each loader's gametest entrypoint
 * (trove-{loader}-gametest) at mod construction (formerly a reflective hop
 * from trove-core's {@code GameTestBootstrap}). A no-op unless
 * {@code -Dtrove.gametest.run=true} is set (Allay's runClientGameTests / runServerGameTests
 * tasks set it); when armed it reads the {@code trove.gametest.*} system-property
 * contract and arms the right runner:
 *
 * <ul>
 *   <li>{@code mode=client} — arm {@link ClientTestRunner} on
 *       {@link ClientLifecycle#onStart} (fires once the client reaches the title
 *       screen on every loader).</li>
 *   <li>{@code mode=server} — arm {@link ServerTestRunner} on
 *       {@link ServerLifecycle#onServerStarted} (fires once the dedicated server
 *       has a level).</li>
 * </ul>
 */
public final class GameTestLauncher {
    private static final String RUN_PROPERTY = "trove.gametest.run";

    /** Idempotency latch — see {@link #bootstrap()}. */
    private static volatile boolean started;

    private GameTestLauncher() {
    }

    /**
     * Arms the game-test runner. Called directly (no reflection) by each
     * loader's gametest entrypoint (trove-{loader}-gametest) at mod
     * construction — which is before {@code ClientLifecycle.onStart} /
     * {@code ServerLifecycle.onServerStarted} dispatch, so the runner subscribes
     * in time. Self-guarded: a no-op unless {@code -Dtrove.gametest.run=true}
     * is set (Allay's runClientGameTests / runServerGameTests set it), and idempotent per
     * JVM via {@link #started} so a stray classpath presence or a second mod
     * construct never double-arms. (This gate used to live in trove-core's
     * reflective {@code GameTestBootstrap.maybeStart()}, removed now that the
     * harness self-starts as its own mod.)
     */
    public static void bootstrap() {
        if (started || !"true".equals(System.getProperty(RUN_PROPERTY))) {
            return;
        }
        started = true;
        Settings settings = Settings.fromSystemProperties();
        if (settings.tests.isEmpty()) {
            System.out.println("[trove-gametest] no tests to run (empty trove.gametest.tests); will exit clean.");
        }
        switch (settings.mode) {
            // client-integration reuses the client runner; its tests connect to a
            // remote dedicated server (ClientTestContext#connectToRemoteServer)
            // instead of building a local world, with Allay launching the server.
            case "client", "client-integration" ->
                    ClientLifecycle.onStart(() -> ClientTestRunner.start(settings));
            case "server" -> {
                try {
                    ServerLifecycle.onServerStarted(server -> ServerTestRunner.run(server, settings));
                } catch (LinkageError consumerAbsent) {
                    // The mod under test isn't loaded on this dedicated server, so the relocated
                    // trove-common it bundles (ServerLifecycle) is absent — the canonical case is a
                    // client-only Fabric mod, which Fabric never loads server-side. There is nothing
                    // server-side to smoke-test, so record a clean skip and exit 0 rather than letting
                    // this NoClassDefFoundError abort the server boot (which reads back as a hard fail).
                    ServerTestRunner.reportModAbsentFromServer(settings);
                }
            }
            default -> System.err.println("[trove-gametest] unknown trove.gametest.mode=" + settings.mode);
        }
    }

    /** Parsed {@code trove.gametest.*} launch contract. */
    public static final class Settings {
        public final String mode;
        public final List<String> tests;
        public final String reportDir;
        public final String username;
        public final int timeoutSeconds;
        public final boolean exitWhenDone;

        Settings(String mode, List<String> tests, String reportDir, String username,
                 int timeoutSeconds, boolean exitWhenDone) {
            this.mode = mode;
            this.tests = tests;
            this.reportDir = reportDir;
            this.username = username;
            this.timeoutSeconds = timeoutSeconds;
            this.exitWhenDone = exitWhenDone;
        }

        static Settings fromSystemProperties() {
            return new Settings(
                    System.getProperty("trove.gametest.mode", "client"),
                    parseList(System.getProperty("trove.gametest.tests", "")),
                    System.getProperty("trove.gametest.report", "run/test-results"),
                    System.getProperty("trove.gametest.username", "Player0"),
                    parseInt(System.getProperty("trove.gametest.timeout"), 300),
                    "true".equals(System.getProperty("trove.gametest.exitWhenDone", "true")));
        }

        private static List<String> parseList(String csv) {
            List<String> out = new ArrayList<>();
            for (String s : csv.split(",")) {
                if (!s.isBlank()) {
                    out.add(s.trim());
                }
            }
            return out;
        }

        private static int parseInt(String value, int fallback) {
            if (value == null || value.isBlank()) {
                return fallback;
            }
            try {
                return Integer.parseInt(value.trim());
            } catch (NumberFormatException e) {
                return fallback;
            }
        }
    }
}
