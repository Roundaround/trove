package me.roundaround.trove.config;

@FunctionalInterface
public interface PendingValueListener<D> {
  void onPendingValueChange(D value);
}
