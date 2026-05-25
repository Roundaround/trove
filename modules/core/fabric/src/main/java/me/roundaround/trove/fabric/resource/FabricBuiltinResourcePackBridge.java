package me.roundaround.trove.fabric.resource;

import me.roundaround.trove.Trove;
import me.roundaround.trove.resource.BuiltinResourcePack;
import me.roundaround.trove.resource.PackActivation;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.fabricmc.fabric.api.resource.v1.pack.PackActivationType;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;

import java.util.Optional;

// Fabric-side adapter for BuiltinResourcePack. ResourceLoader.registerBuiltinPack
// accepts late registrations (callable any time after FabricLoader init), so this
// bridge registers each pack synchronously on the dispatching onRegister call —
// no deferred-event queue needed.
//
// ResourceLoader looks for pack contents under resourcepacks/<packId>/ inside
// the consumer mod JAR; the bridge passes the registration id through verbatim
// to keep the path convention identical across loaders.
public final class FabricBuiltinResourcePackBridge implements BuiltinResourcePack.Bridge {

    @Override
    public void onRegister(BuiltinResourcePack.Registration registration) {
        Optional<ModContainer> container =
                FabricLoader.getInstance().getModContainer(registration.modId());
        if (container.isEmpty()) {
            Trove.LOGGER.warn(
                    "BuiltinResourcePack: mod container '{}' not found when registering pack '{}'; skipping.",
                    registration.modId(),
                    registration.id());
            return;
        }
        ResourceLoader.registerBuiltinPack(
                registration.id(),
                container.get(),
                registration.packName(),
                mapActivation(registration.activation()));
    }

    private static PackActivationType mapActivation(PackActivation activation) {
        return switch (activation) {
            case NORMAL -> PackActivationType.NORMAL;
            case DEFAULT_ENABLED -> PackActivationType.DEFAULT_ENABLED;
            case ALWAYS_ENABLED -> PackActivationType.ALWAYS_ENABLED;
        };
    }
}
