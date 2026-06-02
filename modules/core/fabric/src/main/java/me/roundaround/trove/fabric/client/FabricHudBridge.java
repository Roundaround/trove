package me.roundaround.trove.fabric.client;

import me.roundaround.trove.client.Hud;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;

public final class FabricHudBridge {
    private FabricHudBridge() {
    }

    public static void register() {
        // One dispatcher element that renders the live registration list each frame; addLast = above
        // all vanilla HUD elements.
        HudElementRegistry.addLast(Hud.LAYER_ID, Hud::renderAll);
    }
}
