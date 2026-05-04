package me.roundaround.trove.observable;

@FunctionalInterface
public interface Subscription extends AutoCloseable {
  void close();
}
