package me.roundaround.trove.forge.client;

import me.roundaround.trove.client.Hud;
import net.minecraftforge.client.event.AddGuiOverlayLayersEvent;

public final class ForgeHudBridge {
    private ForgeHudBridge() {
    }

    public static void register() {
        // AddGuiOverlayLayersEvent fires during early Gui setup, ahead of consumers that register in
        // client setup — so add a single dispatcher that renders the live registration list each frame
        // rather than the (then-empty) registrations. add() places it above the vanilla layers.
        AddGuiOverlayLayersEvent.BUS.addListener(event -> event.getLayeredDraw().add(Hud.LAYER_ID, Hud::renderAll));
    }
}
