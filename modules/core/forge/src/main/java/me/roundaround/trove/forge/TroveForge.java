package me.roundaround.trove.forge;

import me.roundaround.trove.env.Env;
import me.roundaround.trove.event.ClientLifecycle;
import me.roundaround.trove.forge.client.ForgeKeyBindingsBridge;
import me.roundaround.trove.forge.event.ForgeEventBridge;
import me.roundaround.trove.forge.network.ForgeNetworkingBridge;
import me.roundaround.trove.forge.resource.ForgeBuiltinResourcePackBridge;
import me.roundaround.trove.forge.util.ForgePathAccessor;
import me.roundaround.trove.util.PathAccessor;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;

// Forge-side core bootstrap. Previously self-registered
// via @Mod("trove_forge_core") + a sidecar mods.toml, which made the
// library show up as its own loaded mod in the consumer's runtime. The
// library is now a pure (non-@Mod) bootstrap utility: each consumer mod's
// own @Mod constructor calls bootstrap(context), and the bundled trove
// core JAR ships without a mods.toml so FML's classpath scan no longer
// treats it as a separately loaded mod.
//
// Idempotent — Env.bootstrap / PathAccessor.bootstrap just overwrite the
// static singletons, so multiple consumer mods bundling the same Trove
// version each call this safely on their own bus group.
public final class TroveForge {
    private TroveForge() {
    }

    public static void bootstrap(FMLJavaModLoadingContext context) {
        boolean client = FMLEnvironment.dist == Dist.CLIENT;
        Env.bootstrap(client ? Env.CLIENT : Env.SERVER);

        ForgePathAccessor pathAccessor = new ForgePathAccessor();
        PathAccessor.bootstrap(pathAccessor);

        new ForgeEventBridge(pathAccessor).register();

        new ForgeBuiltinResourcePackBridge().register();

        new ForgeNetworkingBridge().register(context);
        // Client-only: loading the bridge resolves net.minecraft.client.KeyMapping,
        // absent on a dedicated server. Lazy class-loading skips it when client is false.
        if (client) {
            ForgeKeyBindingsBridge.register();
        }

        // FMLClientSetupEvent is fired on the mod BusGroup, CLIENT-only.
        // getBus(...) is safe to call on either side; the listener fires
        // only on CLIENT.
        FMLClientSetupEvent.getBus(context.getModBusGroup())
                .addListener(event -> ClientLifecycle.dispatchStart());

        // The game-test harness no longer hooks in here: trove-core stopped
        // kicking it off when trove-gametest became its own loader-discoverable
        // test-only mod that self-starts.
        // The ServerStarted dispatch the (relocated) ServerTestRunner arms on is
        // still dispatched on the game bus by ForgeEventBridge above.
    }
}
