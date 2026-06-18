package me.roundaround.trove.gametest;

/**
 * A ready-made server-side smoke test: it asserts the dedicated server reached a
 * running state, its tick loop is advancing, and <em>no Minecraft client class
 * has been loaded</em> into the server JVM. That last check is the automated form
 * of the manual WS-003 dedicated-server crash sweep — it catches a mod that
 * touches a client class on a both-sided path (the recurring
 * {@code NoClassDefFoundError} class of bug), and, for a client-only mod, asserts
 * it is a genuine server-side no-op.
 *
 * <p>Opt-in by design: the build-time scan only sees a consumer's own gametest
 * sources, so a mod enables this by declaring a tiny marked subclass —
 *
 * <pre>{@code
 *   @ServerGameTest
 *   public class FooServerSmokeTest extends ServerSmokeTest {}
 * }</pre>
 *
 * Override {@link #runTest(ServerTestContext)} (calling {@code super.runTest})
 * to add mod-specific server-boot assertions on top of the baseline.
 */
public class ServerSmokeTest implements ServerTest {
    @Override
    public void runTest(ServerTestContext context) {
        // Reaching here already proves boot didn't crash (the runner only fires
        // after the server-started signal). Confirm the world exists and the tick
        // loop is live, then assert nothing client-side was dragged in.
        if (context.overworld() == null) {
            throw new GameTestAssertionException("server has no overworld after start");
        }
        context.waitTicks(3);
        context.assertNoClientClassesLoaded();
    }
}
