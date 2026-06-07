package me.roundaround.trove.forge.client;

import me.roundaround.trove.client.TroveHud;
import net.minecraftforge.client.event.AddGuiOverlayLayersEvent;

public final class ForgeHudBridge {
    private ForgeHudBridge() {
    }

    public static void install() {
        // Install how to claim a slot; TroveHud.enable(modId), called from the consumer @Mod ctor, adds
        // the listener before AddGuiOverlayLayersEvent fires. add() places the dispatcher above the
        // vanilla layers under the consumer's own namespace.
        TroveHud.bootstrapDispatcher(id ->
                AddGuiOverlayLayersEvent.BUS.addListener(event -> event.getLayeredDraw().add(id, TroveHud::renderAll)));
    }
}
