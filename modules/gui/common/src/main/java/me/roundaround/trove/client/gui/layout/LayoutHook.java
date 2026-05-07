package me.roundaround.trove.client.gui.layout;


@FunctionalInterface
public interface LayoutHook<T> {
  void run(T self);

  static <T> LayoutHook<T> noop() {
    return (self) -> {
    };
  }
}
