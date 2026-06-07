package me.roundaround.trove.fabric;

import me.roundaround.allay.api.Entrypoint;
import me.roundaround.trove.env.Env;
import me.roundaround.trove.event.ServerLifecycle;
import me.roundaround.trove.fabric.client.FabricHudBridge;
import me.roundaround.trove.fabric.client.FabricKeyBindingsBridge;
import me.roundaround.trove.fabric.network.FabricNetworkingBridge;
import me.roundaround.trove.fabric.resource.FabricBuiltinResourcePackBridge;
import me.roundaround.trove.fabric.util.FabricPathAccessor;
import me.roundaround.trove.resource.BuiltinResourcePack;
import me.roundaround.trove.util.PathAccessor;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;

// Trove SPEC §5.1: Fabric-side core bootstrap. Registers the loader-neutral
// abstractions (Env, PathAccessor, BuiltinResourcePack) before any consumer
// code runs. ClientLifecycle / ScreenInput dispatch wiring happens via
// mixins in me.roundaround.trove.fabric.mixin.* — those classes call the
// dispatch methods directly.
@Entrypoint(Entrypoint.MAIN)
public final class TroveFabricEntrypoint implements ModInitializer {
    private static FabricPathAccessor pathAccessor;

    @Override
    public void onInitialize() {
        EnvType envType = FabricLoader.getInstance().getEnvironmentType();
        Env.bootstrap(envType == EnvType.CLIENT ? Env.CLIENT : Env.SERVER);

        pathAccessor = new FabricPathAccessor();
        PathAccessor.bootstrap(pathAccessor);

        BuiltinResourcePack.bootstrap(new FabricBuiltinResourcePackBridge());

        new FabricNetworkingBridge().register();
        FabricKeyBindingsBridge.register();

        // HudElementRegistry lives in the client-only fabric-rendering API, so only touch it client-side.
        // Installs the dispatcher strategy; a consumer claims its own <modId>:hud slot via
        // TroveHud.enable(modId) from its client entrypoint.
        if (envType == EnvType.CLIENT) {
            FabricHudBridge.install();
        }

        // Server-started signal for the game-test harness (TR-024). fabric-api's
        // ServerLifecycleEvents is already a core/fabric dep (FabricPathAccessor
        // uses SERVER_STOPPED). Kept even though trove-core no longer kicks off
        // the harness (AL-051 / TR-026: trove-gametest self-starts as its own
        // mod) — the (relocated) gametest ServerTestRunner still arms on this
        // dispatch.
        ServerLifecycleEvents.SERVER_STARTED.register(ServerLifecycle::dispatchServerStarted);
    }

    public static FabricPathAccessor pathAccessor() {
        return pathAccessor;
    }
}
