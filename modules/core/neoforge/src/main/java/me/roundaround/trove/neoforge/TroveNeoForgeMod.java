package me.roundaround.trove.neoforge;

import me.roundaround.trove.env.Env;
import me.roundaround.trove.event.ClientLifecycle;
import me.roundaround.trove.neoforge.event.NeoForgeEventBridge;
import me.roundaround.trove.neoforge.util.NeoForgePathAccessor;
import me.roundaround.trove.util.PathAccessor;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;

// Trove SPEC §5.1: NeoForge-side core bootstrap. Discovered by FML via
// neoforge.mods.toml. The constructor runs at mod load; it bootstraps the
// loader-neutral abstractions (Env, PathAccessor) and wires NeoForge events
// into Trove's ClientLifecycle / ScreenInput dispatchers.
@Mod("trove-neoforge-core")
public final class TroveNeoForgeMod {
    public TroveNeoForgeMod(IEventBus modBus, ModContainer container) {
        Env.bootstrap(FMLEnvironment.getDist() == Dist.CLIENT ? Env.CLIENT : Env.SERVER);

        NeoForgePathAccessor pathAccessor = new NeoForgePathAccessor();
        PathAccessor.bootstrap(pathAccessor);

        new NeoForgeEventBridge(pathAccessor).registerOnGameBus(NeoForge.EVENT_BUS);

        modBus.addListener(FMLClientSetupEvent.class, event -> ClientLifecycle.dispatchStart());
    }
}
