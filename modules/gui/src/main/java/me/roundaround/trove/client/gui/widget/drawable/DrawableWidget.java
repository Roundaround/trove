package me.roundaround.trove.client.gui.widget.drawable;

import net.minecraft.client.gui.ComponentPath;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.navigation.FocusNavigationEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

public abstract class DrawableWidget extends AbstractWidget {
  public DrawableWidget() {
    this(CommonComponents.EMPTY);
  }

  public DrawableWidget(Component message) {
    this(0, 0, message);
  }

  public DrawableWidget(int width, int height) {
    this(width, height, CommonComponents.EMPTY);
  }

  public DrawableWidget(int width, int height, Component message) {
    this(0, 0, width, height, message);
  }

  public DrawableWidget(int x, int y, int width, int height) {
    this(x, y, width, height, CommonComponents.EMPTY);
  }

  public DrawableWidget(int x, int y, int width, int height, Component message) {
    super(x, y, width, height, message);
  }

  @Override
  protected void updateWidgetNarration(NarrationElementOutput builder) {
  }

  @Override
  protected boolean isValidClickButton(MouseButtonInfo input) {
    return false;
  }

  @Override
  public boolean isMouseOver(double mouseX, double mouseY) {
    // Non-interactive widgets must not claim the cursor during Screen mouse-event routing. In MC 26.1+
    // a Screen dispatches a click to getChildAt(x, y) -- the FIRST child whose isMouseOver covers the
    // point -- and to that child alone (it no longer falls through to the next child). A drawable that
    // reported true here would shadow a real, interactive widget sharing that area (e.g. a button under
    // a full-width header label), silently swallowing the click since the drawable itself can't handle
    // it (isValidClickButton is false). Returning false keeps drawables out of event routing entirely.
    // Hover rendering is unaffected: isHovered is computed from the widget bounds in extractRenderState,
    // not from this method.
    return false;
  }

  @Override
  @Nullable
  public ComponentPath nextFocusPath(FocusNavigationEvent navigation) {
    return null;
  }

  @Override
  public boolean isFocused() {
    return false;
  }

  @Override
  public void setFocused(boolean focused) {
  }
}
