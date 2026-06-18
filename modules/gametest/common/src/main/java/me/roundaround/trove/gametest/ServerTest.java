package me.roundaround.trove.gametest;

/**
 * A single headless server-side game test. A consumer marks the implementing
 * class with Allay's {@code @ServerGameTest} (so the build-time scan discovers it
 * and the {@code runServerGameTests} launch passes its FQN to the runner) and
 * implements {@link #runTest(ServerTestContext)} with the test body. The marker
 * annotation and this interface are intentionally separate names so a consumer
 * can write {@code @ServerGameTest class Foo implements ServerTest} without a
 * clash (and so the holder file can also import vanilla's structure-block
 * gametest types if it wants both).
 *
 * <p>The body runs on a dedicated <em>test thread</em>, never the server thread.
 * Every action on {@link ServerTestContext} that touches game state hops onto the
 * server thread internally and blocks the test thread until it completes, so the
 * test reads as straight-line synchronous code even though it is really driving
 * the live server tick loop. Throw (or let an assertion throw) to fail the test;
 * return normally to pass.
 *
 * <p>This is the server-side mirror of {@link ClientTest}: the same custom-runner
 * model (Trove instantiates the holder by FQN, runs it, writes JUnit-XML, picks a
 * process exit code) rather than vanilla's data-driven structure-block framework,
 * so smoke, behaviour, and integration tests all ride one loader-neutral path.
 *
 * <p>Implementations must have a public no-arg constructor (the runner
 * instantiates them reflectively by the FQN the scan recorded).
 */
@FunctionalInterface
public interface ServerTest {
    void runTest(ServerTestContext context) throws Throwable;
}
