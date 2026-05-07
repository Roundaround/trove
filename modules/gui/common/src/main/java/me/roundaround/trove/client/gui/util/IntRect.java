package me.roundaround.trove.client.gui.util;

import net.minecraft.client.gui.layouts.LayoutElement;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.world.inventory.Slot;

@SuppressWarnings("unused")
public record IntRect(Integer left, Integer top, Integer right, Integer bottom) implements FourSided<Integer> {
  private static final int SLOT_SIZE = 16;

  public static IntRect zero() {
    return byBounds(0, 0, 0, 0);
  }

  public static IntRect byBounds(int left, int top, int right, int bottom) {
    return new IntRect(left, top, right, bottom);
  }

  public static IntRect byDimensions(int left, int top, int width, int height) {
    return new IntRect(left, top, left + width, top + height);
  }

  public static IntRect fromSlot(Slot slot) {
    return IntRect.byBounds(slot.x, slot.y, SLOT_SIZE, SLOT_SIZE);
  }

  public static IntRect fromWidget(LayoutElement widget) {
    return IntRect.byDimensions(widget.getX(), widget.getY(), widget.getWidth(), widget.getHeight());
  }

  public static IntRect fromScreenRect(ScreenRectangle screenRect) {
    return IntRect.byDimensions(screenRect.left(), screenRect.top(), screenRect.width(), screenRect.height());
  }

  public int getWidth() {
    return this.right - this.left;
  }

  public int getHeight() {
    return this.bottom - this.top;
  }

  public IntRect expandLeft(int amount) {
    return this.expand(amount, 0, 0, 0);
  }

  public IntRect expandTop(int amount) {
    return this.expand(0, amount, 0, 0);
  }

  public IntRect expandRight(int amount) {
    return this.expand(0, 0, amount, 0);
  }

  public IntRect expandBottom(int amount) {
    return this.expand(0, 0, 0, amount);
  }

  public IntRect expand(int amount) {
    return this.expand(amount, amount, amount, amount);
  }

  public IntRect expand(FourSided<Integer> other) {
    return this.expand(other.left(), other.top(), other.right(), other.bottom());
  }

  public IntRect expand(int left, int top, int right, int bottom) {
    return IntRect.byBounds(this.left - left, this.top - top, this.right + right, this.bottom + bottom);
  }

  public IntRect reduce(int amount) {
    return this.expand(-amount);
  }

  public IntRect reduce(FourSided<Integer> other) {
    return this.expand(-other.left(), -other.top(), -other.right(), -other.bottom());
  }

  public IntRect shift(int amountX, int amountY) {
    return IntRect.byBounds(this.left + amountX, this.top + amountY, this.right + amountX, this.bottom + amountY);
  }

  public IntRect shiftLeft(int amount) {
    return this.shift(-amount, 0);
  }

  public IntRect shiftUp(int amount) {
    return this.shift(0, -amount);
  }

  public IntRect shiftRight(int amount) {
    return this.shift(amount, 0);
  }

  public IntRect shiftDown(int amount) {
    return this.shift(0, amount);
  }

  public ScreenRectangle toScreenRect() {
    return new ScreenRectangle(this.left, this.top, this.getWidth(), this.getHeight());
  }

  public FloatRect toFloatRect() {
    return FloatRect.byBounds(this.left, this.top, this.right, this.bottom);
  }
}
