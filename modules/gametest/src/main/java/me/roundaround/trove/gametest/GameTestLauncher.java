package me.roundaround.trove.gametest;

import me.roundaround.trove.event.ClientLifecycle;
import me.roundaround.trove.event.ServerLifecycle;

import java.util.ArrayList;
import java.util.List;

/**
 * Entry point invoked reflectively by trove-core's {@code GameTestBootstrap}
 * when {@code -Dtrove.gametest.run=true} is set (Allay's runClientTest /
 * runGameTest tasks set it). Reads the {@code trove.gametest.*} system-property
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
    private GameTestLauncher() {
    }

    /** Called reflectively by {@code me.roundaround.trove.event.GameTestBootstrap}. */
    public static void bootstrap() {
        Settings settings = Settings.fromSystemProperties();
        if (settings.tests.isEmpty()) {
            System.out.println("[trove-gametest] no tests to run (empty trove.gametest.tests); will exit clean.");
        }
        switch (settings.mode) {
            case "client" -> ClientLifecycle.onStart(() -> ClientTestRunner.start(settings));
            case "server" -> ServerLifecycle.onServerStarted(server -> ServerTestRunner.run(server, settings));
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
