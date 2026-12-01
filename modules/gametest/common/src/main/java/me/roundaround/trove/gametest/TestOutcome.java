package me.roundaround.trove.gametest;

/** One test's result from an in-session run; {@code failure} is null when it passed. */
public record TestOutcome(String test, boolean passed, long millis, String failure) {
}
