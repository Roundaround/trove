package me.roundaround.trove.gametest.mcp;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** The {@code trove.mcp.*} launch contract, as Allay's {@code -Pallay.mcp} passes it. */
record McpSettings(
        int port,
        Path dir,
        Path tokenFile,
        boolean allowRemoteServers,
        List<String> tests,
        int callTimeoutSeconds
) {
    static final String ENABLED_PROPERTY = "trove.mcp.enabled";
    static final int DEFAULT_PORT = 25587;

    static boolean enabled() {
        return "true".equals(System.getProperty(ENABLED_PROPERTY));
    }

    static McpSettings fromSystemProperties() {
        Path dir = Path.of(System.getProperty("trove.mcp.dir", ".trove-mcp")).toAbsolutePath();
        String tokenFile = System.getProperty("trove.mcp.tokenFile");
        return new McpSettings(
                parseInt(System.getProperty("trove.mcp.port"), DEFAULT_PORT),
                dir,
                tokenFile == null || tokenFile.isBlank() ? dir.resolve("token") : Path.of(tokenFile).toAbsolutePath(),
                "true".equals(System.getProperty("trove.mcp.allowRemoteServers")),
                parseList(System.getProperty("trove.mcp.tests", "")),
                parseInt(System.getProperty("trove.mcp.callTimeout"), 30));
    }

    private static List<String> parseList(String csv) {
        List<String> out = new ArrayList<>();
        for (String part : csv.split(",")) {
            if (!part.isBlank()) {
                out.add(part.trim());
            }
        }
        return List.copyOf(out);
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
