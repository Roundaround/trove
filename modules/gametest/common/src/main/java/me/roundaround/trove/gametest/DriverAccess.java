package me.roundaround.trove.gametest;

import me.roundaround.trove.gametest.screenshot.ScreenshotHarness;

/**
 * Internal: builds the same driver objects the runner hands to tests, for callers outside this
 * package (the MCP bridge). Test code never needs it — tests receive a context from the runner.
 */
public final class DriverAccess {
    private DriverAccess() {
    }

    /** A context observing client ticks and tooltips, with {@code timeoutSeconds} as its per-wait budget. */
    public static ClientTestContext openClientContext(int timeoutSeconds) {
        ClientTestContext context = new ClientTestContext(timeoutSeconds);
        context.attach();
        return context;
    }

    public static void closeClientContext(ClientTestContext context) {
        context.detach();
    }

    /** An in-world driver over whatever world the client has loaded; its calls fail cleanly if none is. */
    public static ClientWorld world(ClientTestContext context) {
        return new ClientWorld(context);
    }

    /** A driver over whatever container menu is open. */
    public static ClientMenu menu(ClientTestContext context) {
        return new ClientMenu(context);
    }

    public static ScreenshotHarness screenshots(ClientTestContext context) {
        return context.screenshotHarness();
    }

    /** Run compiled client tests in the live session; see {@code ClientTestRunner#runInSession}. */
    public static java.util.List<TestOutcome> runClientTests(
            ClientTestContext context, java.util.List<String> tests, boolean stopOnFailure) {
        return ClientTestRunner.runInSession(context, tests, stopOnFailure);
    }

    /** Whether the client is past its startup screens and ready to be driven. */
    public static boolean isPastStartup(net.minecraft.client.Minecraft mc) {
        return ClientTestRunner.isPastStartup(mc);
    }

    /** Drain the restores registered through {@link ClientTestContext#onCleanup}. */
    public static void runCleanups(ClientTestContext context) {
        context.runCleanups();
    }
}
