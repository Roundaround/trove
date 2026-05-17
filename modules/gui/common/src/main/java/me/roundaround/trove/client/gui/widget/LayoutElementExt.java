package me.roundaround.trove.client.gui.widget;

import me.roundaround.allay.api.InjectedInterface;
import me.roundaround.trove.client.gui.util.Coords;
import me.roundaround.trove.client.gui.util.Dimensions;
import me.roundaround.trove.client.gui.util.IntRect;
import net.minecraft.client.gui.layouts.LayoutElement;

/**
 * Tuple-returning convenience helpers ({@link #getBounds()},
 * {@link #getPosition()}, {@link #getDimensions()}) over LayoutElement's
 * four scalar accessors ({@code getX} / {@code getY} / {@code getWidth} /
 * {@code getHeight}). Widget code constantly needs the bounding rect,
 * position, or size as a single object; the vanilla surface only exposes
 * the four scalars.
 *
 * <p>Injected onto every {@link net.minecraft.client.gui.components.AbstractWidget}
 * subclass at runtime via {@code AbstractWidgetMixin}: any vanilla button,
 * edit box, slider, plus every Trove widget that descends from
 * {@code DrawableWidget}, transparently gains the three helpers.
 *
 * <p>At compile time the consumer's compiler does not know
 * {@code AbstractWidget implements LayoutElementExt} until Allay's library-
 * JAR corpus scan (AL-018) folds Trove's interface-injection metadata into
 * the consumer's mod manifest. Until that lands, call sites must cast
 * explicitly ({@code ((LayoutElementExt) widget).getBounds()}); the runtime
 * mixin guarantees the cast succeeds for every {@code AbstractWidget}.
 *
 * <p>Coverage is widgets only. Vanilla {@code Layout} implementations
 * (e.g. {@code LinearLayout}, {@code GridLayout}, {@code FrameLayout},
 * {@code HeaderAndFooterLayout}) implement {@link LayoutElement} directly
 * rather than extending {@code AbstractWidget}, so they do not pick up the
 * helpers through this mixin. Trove's own {@code DrawableWidget} descendants
 * do extend {@code AbstractWidget} and are covered.
 */
@InjectedInterface
public interface LayoutElementExt extends LayoutElement {
  default IntRect getBounds() {
    return IntRect.byDimensions(this.getX(), this.getY(), this.getWidth(), this.getHeight());
  }

  default Coords getPosition() {
    return Coords.of(this.getX(), this.getY());
  }

  default Dimensions getDimensions() {
    return Dimensions.of(this.getWidth(), this.getHeight());
  }
}
