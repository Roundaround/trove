package me.roundaround.trove.config;

@FunctionalInterface
public interface SavedValueListener<D> {
  void onSavedValueChange(D value);
}
