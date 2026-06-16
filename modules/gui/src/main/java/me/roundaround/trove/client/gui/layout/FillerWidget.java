package me.roundaround.trove.client.gui.layout;

import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.layouts.LayoutElement;
import java.util.function.Consumer;

public class FillerWidget extends SizableLayoutWidget {
  public FillerWidget(int width, int height) {
    super(width, height);
  }

  public static FillerWidget empty() {
    return new FillerWidget(0, 0);
  }

  public static FillerWidget ofWidth(int width) {
    return new FillerWidget(width, 0);
  }

  public static FillerWidget ofHeight(int height) {
    return new FillerWidget(0, height);
  }

  public static FillerWidget ofSize(int width, int height) {
    return new FillerWidget(width, height);
  }

  @Override
  public void visitChildren(Consumer<LayoutElement> consumer) {
  }

  @Override
  public void removeChildren() {
    // A filler holds no children.
  }

  @Override
  public void visitWidgets(Consumer<AbstractWidget> consumer) {
  }
}
