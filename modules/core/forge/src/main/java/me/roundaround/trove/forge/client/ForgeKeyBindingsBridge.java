package me.roundaround.trove.forge.client;

import me.roundaround.trove.client.KeyBindings;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;

public final class ForgeKeyBindingsBridge {
    private ForgeKeyBindingsBridge() {
    }

    public static void register() {
        RegisterKeyMappingsEvent.BUS.addListener(event -> {
            for (var km : KeyBindings.pending()) {
                event.register(km);
            }
            KeyBindings.bootstrap(event::register);
        });
    }
}
