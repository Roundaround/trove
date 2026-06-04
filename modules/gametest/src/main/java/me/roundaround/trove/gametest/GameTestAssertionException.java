package me.roundaround.trove.gametest;

/**
 * Thrown by the {@code assert*} / {@code waitFor*} helpers when an expectation
 * fails or a wait times out. The runner catches it (and any other Throwable),
 * records the test as failed, and continues with the next test.
 */
public class GameTestAssertionException extends RuntimeException {
    public GameTestAssertionException(String message) {
        super(message);
    }

    public GameTestAssertionException(String message, Throwable cause) {
        super(message, cause);
    }
}
