package me.roundaround.trove.neoforge;

import me.roundaround.trove.env.Env;
import me.roundaround.trove.event.ClientLifecycle;
import me.roundaround.trove.neoforge.client.NeoForgeHudBridge;
import me.roundaround.trove.neoforge.client.NeoForgeKeyBindingsBridge;
import me.roundaround.trove.neoforge.event.NeoForgeEventBridge;
import me.roundaround.trove.neoforge.network.NeoForgeNetworkingBridge;
import me.roundaround.trove.neoforge.resource.NeoForgeBuiltinResourcePackBridge;
import me.roundaround.trove.neoforge.util.NeoForgePathAccessor;
import me.roundaround.trove.util.PathAccessor;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;

// Trove SPEC §5.1: NeoForge-side core bootstrap. Previously self-registered
// via @Mod("trove_neoforge_core") + a sidecar neoforge.mods.toml, which made
// the library show up as its own loaded mod in the consumer's runtime. The
// library is now a pure (non-@Mod) bootstrap utility: each consumer mod's
// own @Mod constructor calls bootstrap(modBus, container), and the bundled
// trove core JAR ships without a neoforge.mods.toml so FML's classpath scan
// no longer treats it as a separately loaded mod.
//
// Idempotent — Env.bootstrap / PathAccessor.bootstrap just overwrite the
// static singletons, so multiple consumer mods bundling the same Trove
// version each call this safely on their own event bus.
public final class TroveNeoForge {
    private TroveNeoForge() {
    }

    public static void bootstrap(IEventBus modBus, ModContainer container) {
        Env.bootstrap(FMLEnvironment.getDist() == Dist.CLIENT ? Env.CLIENT : Env.SERVER);

        NeoForgePathAccessor pathAccessor = new NeoForgePathAccessor();
        PathAccessor.bootstrap(pathAccessor);

        new NeoForgeEventBridge(pathAccessor).registerOnGameBus(NeoForge.EVENT_BUS);

        new NeoForgeBuiltinResourcePackBridge().register(modBus);

        new NeoForgeNetworkingBridge().register(modBus, container.getModId());
        NeoForgeKeyBindingsBridge.register(modBus);
        // HUD lives in the client-only rendering API; install the dispatcher strategy on the client
        // only, so TroveHud.enable(modId) is a no-op (and links no client class) on a dedicated server.
        // The consumer claims its own <modId>:hud slot via TroveHud.enable(modId) from its @Mod ctor.
        if (FMLEnvironment.getDist() == Dist.CLIENT) {
            NeoForgeHudBridge.install(modBus);
        }

        modBus.addListener(FMLClientSetupEvent.class, event -> ClientLifecycle.dispatchStart());

        // The game-test harness (TR-024) no longer hooks in here: trove-core
        // stopped kicking it off under AL-051 / TR-026, when trove-gametest
        // became its own loader-discoverable test-only mod that self-starts.
        // The ServerStarted dispatch the (relocated) ServerTestRunner arms on is
        // still registered on the game bus by NeoForgeEventBridge above.
    }
}
