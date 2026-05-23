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
 * <p>Injected onto {@link net.minecraft.client.gui.components.AbstractWidget}
 * via this interface's {@link me.roundaround.allay.api.InjectedInterface}
 * annotation. Allay's AL-018 library-JAR corpus scan reads the annotation
 * from the published bytecode and writes the loader-appropriate sidecar
 * into the consumer's manifest at bundle time
 * ({@code custom.loom:injected_interfaces} inside {@code fabric.mod.json}
 * for Fabric, {@code META-INF/interface_injections.json} for NeoForge /
 * Forge). Each loader's runtime then grafts {@code LayoutElementExt} onto
 * {@code AbstractWidget}'s implements list at class load, so any vanilla
 * button, edit box, slider, plus every Trove widget that descends from
 * {@code DrawableWidget}, transparently gains the three helpers.
 *
 * <p>The pre-AL-018 design carried a redundant SpongePowered Mixin
 * (`AbstractWidgetMixin implements LayoutElementExt`) alongside this
 * annotation as a runtime-injection vehicle. NeoForge's class loader
 * tripped on the resulting double injection with
 * {@code IncompatibleClassChangeError: Conflicting default methods:
 * LayoutElement.setPosition} once classloading reached the loading screen
 * (Fabric silently de-duped, masking the issue). The mixin was retired in
 * favour of the @InjectedInterface-only path — both injection mechanisms
 * targeted the same outcome, and the manifest-side one is what every
 * loader's classloader natively understands.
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
