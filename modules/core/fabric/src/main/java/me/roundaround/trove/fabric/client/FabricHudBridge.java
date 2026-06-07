package me.roundaround.trove.fabric.client;

import me.roundaround.trove.client.TroveHud;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;

public final class FabricHudBridge {
    private FabricHudBridge() {
    }

    public static void install() {
        // Don't claim a slot yet — install how to. TroveHud.enable(modId) claims one dispatcher element
        // under the consumer's own namespace (addLast = above all vanilla HUD elements).
        TroveHud.bootstrapDispatcher(id -> HudElementRegistry.addLast(id, TroveHud::renderAll));
    }
}
