package me.roundaround.trove.client.gui.layout.linear;

import me.roundaround.trove.client.gui.layout.LayoutHookWithParent;
import me.roundaround.trove.client.gui.util.Alignment;
import me.roundaround.trove.client.gui.util.Spacing;
import net.minecraft.client.gui.layouts.LayoutElement;

public interface LinearLayoutCellConfigurator<T extends LayoutElement> {
  T getWidget();

  void layoutHook(LayoutHookWithParent<LinearLayoutWidget, T> layoutHook);

  void margin(Spacing margin);

  void align(Alignment align);

  default void alignStart() {
    this.align(Alignment.START);
  }

  default void alignCenter() {
    this.align(Alignment.CENTER);
  }

  default void alignEnd() {
    this.align(Alignment.END);
  }
}
