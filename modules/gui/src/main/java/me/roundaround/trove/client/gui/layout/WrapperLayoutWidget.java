package me.roundaround.trove.client.gui.layout;

import java.util.function.Consumer;
import net.minecraft.client.gui.layouts.LayoutElement;

public class WrapperLayoutWidget<T extends LayoutElement> extends SizableLayoutWidget {
  protected final T widget;

  private final LayoutHookWithParent<WrapperLayoutWidget<T>, T> layoutHook;

  public WrapperLayoutWidget(T widget) {
    this(widget, null);
  }

  public WrapperLayoutWidget(T widget, LayoutHookWithParent<WrapperLayoutWidget<T>, T> layoutHook) {
    this(0, 0, 1, 1, widget, layoutHook);
  }

  public WrapperLayoutWidget(
      int x, int y, int width, int height, T widget, LayoutHookWithParent<WrapperLayoutWidget<T>, T> layoutHook
  ) {
    super(x, y, width, height);

    this.widget = widget;
    this.layoutHook = layoutHook;
  }

  public T getWidget() {
    return this.widget;
  }

  @Override
  public void arrangeElements() {
    if (this.layoutHook != null) {
      this.layoutHook.run(this, this.widget);
    }
    super.arrangeElements();
  }

  @Override
  public void visitChildren(Consumer<LayoutElement> consumer) {
    consumer.accept(this.widget);
  }

  @Override
  public void removeChildren() {
    // The single wrapped widget is final and structural to this wrapper; nothing to remove.
  }

  public static <T extends LayoutElement> Builder<T> builder(T widget) {
    return new Builder<>(widget);
  }

  public static class Builder<T extends LayoutElement> {
    private final T widget;

    private LayoutHookWithParent<WrapperLayoutWidget<T>, T> layoutHook;
    private int x;
    private int y;
    private int width = 1;
    private int height = 1;

    private Builder(T widget) {
      this.widget = widget;
    }

    public Builder<T> setX(int x) {
      this.x = x;
      return this;
    }

    public Builder<T> setY(int y) {
      this.y = y;
      return this;
    }

    public Builder<T> setPos(int x, int y) {
      this.x = x;
      this.y = y;
      return this;
    }

    public Builder<T> setWidth(int width) {
      this.width = width;
      return this;
    }

    public Builder<T> setHeight(int height) {
      this.height = height;
      return this;
    }

    public Builder<T> setDimensions(int width, int height) {
      this.width = width;
      this.height = height;
      return this;
    }

    public Builder<T> setPositionAndDimensions(int x, int y, int width, int height) {
      this.x = x;
      this.y = y;
      this.width = width;
      this.height = height;
      return this;
    }

    public Builder<T> setLayoutHook(LayoutHookWithParent<WrapperLayoutWidget<T>, T> layoutHook) {
      this.layoutHook = layoutHook;
      return this;
    }

    public WrapperLayoutWidget<T> build() {
      return new WrapperLayoutWidget<>(this.x, this.y, this.width, this.height, this.widget, this.layoutHook);
    }
  }
}
