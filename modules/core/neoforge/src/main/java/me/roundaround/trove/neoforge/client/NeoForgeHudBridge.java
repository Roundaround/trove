package me.roundaround.trove.neoforge.client;

import me.roundaround.trove.client.Hud;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;

public final class NeoForgeHudBridge {
    private NeoForgeHudBridge() {
    }

    public static void register(IEventBus modBus) {
        // One dispatcher layer that renders the live registration list each frame, above the vanilla
        // layers — keeps consumer registration timing irrelevant.
        modBus.addListener(RegisterGuiLayersEvent.class,
                event -> event.registerAboveAll(Hud.LAYER_ID, Hud::renderAll));
    }
}
