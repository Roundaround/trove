package me.roundaround.trove.gametest;

/**
 * A single end-to-end client game test. A consumer marks the implementing class
 * with Allay's {@code @ClientGameTest} (so the build-time scan discovers it and
 * the {@code runClientGameTests} launch passes its FQN to the runner) and implements
 * {@link #runTest(ClientTestContext)} with the test body. The marker annotation
 * and this interface are intentionally separate names so a consumer can write
 * {@code @ClientGameTest class Foo implements ClientTest} without a clash.
 *
 * <p>The body runs on a dedicated <em>test thread</em>, never the client render
 * thread. Every action on {@link ClientTestContext} / {@link ClientWorld} that
 * touches game state hops onto the render thread internally and blocks the test
 * thread until it completes, so the test reads as straight-line synchronous code
 * even though it is really driving the live tick loop. Throw (or let an assertion
 * throw) to fail the test; return normally to pass.
 *
 * <p>Implementations must have a public no-arg constructor (the runner
 * instantiates them reflectively by the FQN the scan recorded).
 */
@FunctionalInterface
public interface ClientTest {
    void runTest(ClientTestContext context) throws Throwable;
}
