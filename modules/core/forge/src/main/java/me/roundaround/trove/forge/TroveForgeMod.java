package me.roundaround.trove.forge;

import me.roundaround.trove.env.Env;
import me.roundaround.trove.event.ClientLifecycle;
import me.roundaround.trove.forge.event.ForgeEventBridge;
import me.roundaround.trove.forge.util.ForgePathAccessor;
import me.roundaround.trove.util.PathAccessor;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;

// Trove SPEC §5.1: Forge-side core bootstrap. Discovered by FML via
// META-INF/mods.toml. The constructor runs at mod load; it bootstraps the
// loader-neutral abstractions (Env, PathAccessor) and wires Forge events
// into Trove's ClientLifecycle / ScreenInput dispatchers.
//
// Constructor shape per FMLModContainer.constructMod (Forge 26.1-62.0.9):
// either no-args or (FMLJavaModLoadingContext). We take the context so we
// can resolve the mod's BusGroup for FMLClientSetupEvent.
@Mod("trove_forge_core")
public final class TroveForgeMod {
    public TroveForgeMod(FMLJavaModLoadingContext context) {
        Env.bootstrap(FMLEnvironment.dist == Dist.CLIENT ? Env.CLIENT : Env.SERVER);

        ForgePathAccessor pathAccessor = new ForgePathAccessor();
        PathAccessor.bootstrap(pathAccessor);

        new ForgeEventBridge(pathAccessor).register();

        // FMLClientSetupEvent is fired on the mod BusGroup, CLIENT-only.
        // getBus(...) is safe to call on either side; the listener fires
        // only on CLIENT.
        FMLClientSetupEvent.getBus(context.getModBusGroup())
                .addListener(event -> ClientLifecycle.dispatchStart());
    }
}
