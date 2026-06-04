package me.roundaround.trove.neoforge.event;

import me.roundaround.trove.event.ClientLifecycle;
import me.roundaround.trove.event.ScreenInput;
import me.roundaround.trove.event.ScreenLifecycle;
import me.roundaround.trove.event.ServerLifecycle;
import me.roundaround.trove.neoforge.util.NeoForgePathAccessor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.event.GameShuttingDownEvent;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

// Trove SPEC §5.1: NeoForge-side event bridge. Subscribes to NeoForge's
// native event surface and fans events into Trove's loader-neutral
// ClientLifecycle / ScreenInput dispatchers. Loader-internal — consumer
// code never references this class.
public final class NeoForgeEventBridge {
    private final NeoForgePathAccessor pathAccessor;

    public NeoForgeEventBridge(NeoForgePathAccessor pathAccessor) {
        this.pathAccessor = pathAccessor;
    }

    public void registerOnGameBus(IEventBus gameBus) {
        gameBus.addListener(ClientTickEvent.Post.class, event -> ClientLifecycle.dispatchTick());
        gameBus.addListener(GameShuttingDownEvent.class, event -> ClientLifecycle.dispatchStop());
        gameBus.addListener(ScreenEvent.KeyPressed.Pre.class, this::onScreenKeyPressed);
        gameBus.addListener(ScreenEvent.Init.Post.class,
                event -> ScreenLifecycle.dispatchAfterInit(event.getScreen()));
        gameBus.addListener(ServerAboutToStartEvent.class,
                event -> this.pathAccessor.onServerStarting(event.getServer()));
        gameBus.addListener(ServerStartedEvent.class,
                event -> ServerLifecycle.dispatchServerStarted(event.getServer()));
        gameBus.addListener(ServerStoppedEvent.class,
                event -> this.pathAccessor.onServerStopped());
    }

    private void onScreenKeyPressed(ScreenEvent.KeyPressed.Pre event) {
        if (ScreenInput.dispatch(event.getScreen(), event.getKeyEvent())) {
            event.setCanceled(true);
        }
    }
}
