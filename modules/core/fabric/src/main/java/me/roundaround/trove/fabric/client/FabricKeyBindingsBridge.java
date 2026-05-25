package me.roundaround.trove.fabric.client;

import me.roundaround.trove.client.KeyBindings;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;

public final class FabricKeyBindingsBridge {
    private FabricKeyBindingsBridge() {
    }

    public static void register() {
        KeyBindings.bootstrap(KeyMappingHelper::registerKeyMapping);
    }
}
