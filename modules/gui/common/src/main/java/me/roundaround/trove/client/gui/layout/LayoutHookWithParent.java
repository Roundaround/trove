package me.roundaround.trove.client.gui.layout;


@FunctionalInterface
public interface LayoutHookWithParent<P, S> {
  void run(P parent, S self);

  static <P, S> LayoutHookWithParent<P, S> noop() {
    return (P parent, S self) -> {
    };
  }
}
