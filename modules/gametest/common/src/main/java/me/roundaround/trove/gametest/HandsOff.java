package me.roundaround.trove.gametest;

/**
 * Client test runs leave the user's mouse, keyboard and focus alone: real input is dropped, the cursor is never
 * locked or warped, and the game acts as if its window were focused. Trove's simulated input calls
 * {@code MouseHandler} and {@code KeyboardHandler} directly, so tests still drive the game. Off with
 * {@code -Dtrove.gametest.handsOff=false}.
 */
public final class HandsOff {
    public static final boolean ACTIVE = "true".equals(System.getProperty("trove.gametest.run"))
            && System.getProperty("trove.gametest.mode", "client").startsWith("client")
            && !"false".equals(System.getProperty("trove.gametest.handsOff"));

    private HandsOff() {
    }
}
