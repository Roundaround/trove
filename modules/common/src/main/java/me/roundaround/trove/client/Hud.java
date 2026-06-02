package me.roundaround.trove.client;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Loader-neutral registration of in-game HUD elements, rendered on top of the vanilla HUD.
 *
 * <p>Drawing into {@link net.minecraft.client.gui.Gui#extractRenderState} directly (e.g. via a TAIL
 * mixin) is <em>not</em> a reliable way to add HUD content on MC 26.1: the new {@code GuiRenderState}
 * culls draws whose bounds resolve to null, which they do when they inherit the scissor/stratum state
 * the vanilla HUD layers leave behind. A consumer's element must instead be a real HUD <em>layer</em>,
 * which each loader renders with clean per-layer state.
 *
 * <p>Each loader bridge wires a single dispatcher layer ({@link #renderAll}) into its HUD system,
 * above the vanilla layers; that dispatcher renders the live registration list every frame. Going
 * through one always-present dispatcher (rather than registering each consumer layer with the loader
 * directly) makes registration timing irrelevant — notably on Forge, whose {@code
 * AddGuiOverlayLayersEvent} fires during early Gui setup, racing ahead of consumers that register in
 * client setup. Register any time before/after the game window exists; first render picks it up.
 */
public final class Hud {
    /** Id of the single per-loader dispatcher layer the bridges register. */
    public static final Identifier LAYER_ID = Identifier.fromNamespaceAndPath("trove", "hud");

    private static final List<Registration> REGISTRATIONS = new CopyOnWriteArrayList<>();

    private Hud() {
    }

    /** A HUD element render callback, invoked during the gui extract phase. */
    @FunctionalInterface
    public interface Layer {
        void render(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker);
    }

    public record Registration(Identifier id, Layer layer) {
        public Registration {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(layer, "layer");
        }
    }

    /** Register a HUD layer under {@code id}, drawn above the vanilla HUD. */
    public static void register(Identifier id, Layer layer) {
        REGISTRATIONS.add(new Registration(id, layer));
    }

    /**
     * Render every registered layer, in registration order. Loader bridges bind this to a single HUD
     * layer placed above the vanilla HUD — not for consumers to call directly.
     */
    public static void renderAll(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker) {
        for (Registration registration : REGISTRATIONS) {
            registration.layer().render(graphics, deltaTracker);
        }
    }
}
