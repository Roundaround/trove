package me.roundaround.trove.gametest.screenshot;

import net.minecraft.client.gui.components.AbstractWidget;

/**
 * A rectangle for {@link ScreenshotSpec} crops and redactions, normalized to
 * framebuffer pixels at capture time.
 *
 * <ul>
 *   <li>{@link #gui} — GUI-scaled coordinates (what screen code works in),
 *       multiplied by the live GUI scale at capture. The primary form.</li>
 *   <li>{@link #widget} — anchored to a live widget's bounds so the region
 *       follows layout changes; the class form resolves via the test
 *       context's widget lookup at capture time.</li>
 *   <li>{@link #pixels} — raw framebuffer escape hatch.</li>
 * </ul>
 */
public final class Region {
  enum Kind {
    GUI,
    WIDGET_INSTANCE,
    WIDGET_CLASS,
    PIXELS,
  }

  private final Kind kind;
  private final int x;
  private final int y;
  private final int width;
  private final int height;
  private final AbstractWidget widget;
  private final Class<? extends AbstractWidget> widgetType;

  private Region(
      Kind kind, int x, int y, int width, int height,
      AbstractWidget widget, Class<? extends AbstractWidget> widgetType
  ) {
    this.kind = kind;
    this.x = x;
    this.y = y;
    this.width = width;
    this.height = height;
    this.widget = widget;
    this.widgetType = widgetType;
  }

  public static Region gui(int x, int y, int width, int height) {
    return new Region(Kind.GUI, x, y, width, height, null, null);
  }

  public static Region widget(AbstractWidget widget) {
    return new Region(Kind.WIDGET_INSTANCE, 0, 0, 0, 0, widget, null);
  }

  public static Region widget(Class<? extends AbstractWidget> widgetType) {
    return new Region(Kind.WIDGET_CLASS, 0, 0, 0, 0, null, widgetType);
  }

  public static Region pixels(int x, int y, int width, int height) {
    return new Region(Kind.PIXELS, x, y, width, height, null, null);
  }

  Kind kind() {
    return this.kind;
  }

  AbstractWidget widgetInstance() {
    return this.widget;
  }

  Class<? extends AbstractWidget> widgetType() {
    return this.widgetType;
  }

  /** Scale a GUI/PIXELS region to framebuffer pixels ({@code scale} is 1 for PIXELS). */
  PixelRect scaled(int scale) {
    return new PixelRect(this.x * scale, this.y * scale, this.width * scale, this.height * scale);
  }

  /** A resolved framebuffer-space rectangle. */
  record PixelRect(int x, int y, int width, int height) {
  }
}
