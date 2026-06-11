package me.roundaround.trove.neoforge;

import me.roundaround.trove.env.Env;
import me.roundaround.trove.event.ClientLifecycle;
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

// NeoForge-side core bootstrap. Previously self-registered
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
        boolean client = FMLEnvironment.getDist() == Dist.CLIENT;
        Env.bootstrap(client ? Env.CLIENT : Env.SERVER);

        NeoForgePathAccessor pathAccessor = new NeoForgePathAccessor();
        PathAccessor.bootstrap(pathAccessor);

        new NeoForgeEventBridge(pathAccessor).registerOnGameBus(NeoForge.EVENT_BUS);

        new NeoForgeBuiltinResourcePackBridge().register(modBus);

        new NeoForgeNetworkingBridge().register(modBus, container.getModId());
        // Client-only: loading the bridge resolves net.minecraft.client.KeyMapping,
        // absent on a dedicated server. Lazy class-loading skips it when client is false.
        if (client) {
            NeoForgeKeyBindingsBridge.register(modBus);
        }

        modBus.addListener(FMLClientSetupEvent.class, event -> ClientLifecycle.dispatchStart());

        // The game-test harness no longer hooks in here: trove-core stopped
        // kicking it off when trove-gametest became its own loader-discoverable
        // test-only mod that self-starts.
        // The ServerStarted dispatch the (relocated) ServerTestRunner arms on is
        // still registered on the game bus by NeoForgeEventBridge above.
    }
}
