package me.roundaround.trove.client;

import me.roundaround.trove.Trove;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Loader-neutral registration of in-game HUD elements, rendered on top of the vanilla HUD.
 *
 * <p>Drawing into {@link net.minecraft.client.gui.Gui#extractRenderState} directly (e.g. via a TAIL
 * mixin) is <em>not</em> a reliable way to add HUD content on MC 26.1: the new {@code GuiRenderState}
 * culls draws whose bounds resolve to null, which they do when they inherit the scissor/stratum state
 * the vanilla HUD layers leave behind. A consumer's element must instead be a real HUD <em>layer</em>,
 * which each loader renders with clean per-layer state.
 *
 * <p>A consumer opts in once with {@link #enable(String)} at mod-construction time. That claims a
 * single dispatcher layer — id {@code <modId>:hud}, above the vanilla layers — which renders the live
 * {@link #register(Identifier, Layer) registration} list every frame. Going through one always-present
 * dispatcher makes registration timing irrelevant: elements may be registered any time, notably after
 * the loader's layer-collection event (e.g. Forge's {@code AddGuiOverlayLayersEvent} fires during early
 * Gui setup, ahead of consumers that register in client setup).
 *
 * <p>The dispatcher id is namespaced per consumer ({@code <modId>:hud}, not a shared {@code trove:hud})
 * so that two mods each bundling their own relocated copy of Trove never collide on one global layer
 * id. Opt-in also means a mod that never draws on the HUD never claims a slot at all.
 */
public final class TroveHud {
    private static final List<Registration> REGISTRATIONS = new CopyOnWriteArrayList<>();

    /** Installed (client-only) by the active loader's bootstrap; {@code null} on a dedicated server. */
    private static volatile Dispatcher dispatcher;
    private static final AtomicBoolean enabled = new AtomicBoolean(false);
    private static volatile boolean warnedRegisterWithoutEnable;

    private TroveHud() {
    }

    /** A HUD element render callback, invoked during the gui extract phase. */
    @FunctionalInterface
    public interface Layer {
        void render(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker);
    }

    /**
     * Loader strategy for claiming a single dispatcher layer (rendering {@link #renderAll}) above the
     * vanilla HUD, under the given id. Installed by the loader bootstrap; invoked by {@link #enable}.
     */
    @FunctionalInterface
    public interface Dispatcher {
        void claim(Identifier id);
    }

    public record Registration(Identifier id, Layer layer) {
        public Registration {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(layer, "layer");
        }
    }

    /** Loader bootstrap (client-only) installs how to claim a HUD slot. Not for consumers. */
    public static void bootstrapDispatcher(Dispatcher dispatcher) {
        TroveHud.dispatcher = dispatcher;
    }

    /**
     * Opt into Trove's in-game HUD. Claims a {@code <modId>:hud} dispatcher layer above the vanilla
     * HUD, through which this mod's {@link #register registered} elements are drawn.
     *
     * <p>Call once, at mod-construction time — Fabric {@code onInitializeClient}; the NeoForge/Forge
     * {@code @Mod} constructor body (<em>not</em> inside a client-setup listener, which runs after the
     * loader's layer-collection event) — before any {@link #register} call. Idempotent, and a no-op on
     * the dedicated server (no HUD dispatcher is installed there).
     */
    public static void enable(String modId) {
        Objects.requireNonNull(modId, "modId");
        Dispatcher d = dispatcher;
        if (d != null && enabled.compareAndSet(false, true)) {
            d.claim(Identifier.fromNamespaceAndPath(modId, "hud"));
        }
    }

    /** Register a HUD element, drawn above the vanilla HUD. Requires a prior {@link #enable(String)}. */
    public static void register(Identifier id, Layer layer) {
        REGISTRATIONS.add(new Registration(id, layer));
        if (dispatcher != null && !enabled.get() && !warnedRegisterWithoutEnable) {
            warnedRegisterWithoutEnable = true;
            Trove.LOGGER.warn(
                "TroveHud.register({}) was called without a prior TroveHud.enable(<modId>): no dispatcher " +
                    "layer has been claimed, so registered HUD elements will not render. Call " +
                    "TroveHud.enable(<yourModId>) at mod-construction time.", id);
        }
    }

    /**
     * Render every registered element, in registration order. Bound by the loader bridge to the single
     * dispatcher layer — not for consumers to call directly.
     */
    public static void renderAll(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker) {
        for (Registration registration : REGISTRATIONS) {
            registration.layer().render(graphics, deltaTracker);
        }
    }
}
