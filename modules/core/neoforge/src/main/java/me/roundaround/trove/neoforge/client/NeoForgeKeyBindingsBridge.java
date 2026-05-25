package me.roundaround.trove.neoforge.client;

import me.roundaround.trove.client.KeyBindings;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;

public final class NeoForgeKeyBindingsBridge {
    private NeoForgeKeyBindingsBridge() {
    }

    public static void register(IEventBus modBus) {
        modBus.addListener(RegisterKeyMappingsEvent.class, event -> {
            for (var km : KeyBindings.pending()) {
                event.register(km);
            }
            KeyBindings.bootstrap(event::register);
        });
    }
}
