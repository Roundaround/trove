package me.roundaround.trove.neoforge.client;

import me.roundaround.trove.client.TroveHud;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;

public final class NeoForgeHudBridge {
    private NeoForgeHudBridge() {
    }

    public static void install(IEventBus modBus) {
        // Install how to claim a slot; TroveHud.enable(modId), called from the consumer @Mod ctor, adds
        // the listener before RegisterGuiLayersEvent fires and registers one dispatcher above the
        // vanilla layers under the consumer's own namespace.
        TroveHud.bootstrapDispatcher(id -> modBus.addListener(RegisterGuiLayersEvent.class,
                event -> event.registerAboveAll(id, TroveHud::renderAll)));
    }
}
