package me.roundaround.trove.forge.event;

import me.roundaround.trove.event.ClientLifecycle;
import me.roundaround.trove.event.ScreenInput;
import me.roundaround.trove.event.ScreenLifecycle;
import me.roundaround.trove.event.ServerLifecycle;
import me.roundaround.trove.forge.util.ForgePathAccessor;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.event.GameShuttingDownEvent;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;

import java.util.function.Predicate;

// Trove SPEC §5.1: Forge-side event bridge — analog of NeoForgeEventBridge.
// Forge 26.1's event API exposes a static BUS field on each event type;
// addListener(Consumer) attaches a non-cancelling listener, addListener
// with a Predicate attaches a maybe-cancelling listener (true → cancel).
// Loader-internal — consumer code never references this class.
public final class ForgeEventBridge {
    private final ForgePathAccessor pathAccessor;

    public ForgeEventBridge(ForgePathAccessor pathAccessor) {
        this.pathAccessor = pathAccessor;
    }

    public void register() {
        // Per-tick dispatch is driven by trove-core-forge's MinecraftMixin (Minecraft#tick HEAD),
        // NOT the eventbus: Forge's eventbus-7 ClientTickEvent.Post.BUS listener never fired in the
        // dev / game-test launch (post()'s compiled invoker excluded this construction-time
        // listener), starving every ClientLifecycle.onTick subscriber. See MinecraftMixin.

        GameShuttingDownEvent.BUS.addListener(event -> ClientLifecycle.dispatchStop());

        ScreenEvent.Init.Post.BUS.addListener(
                event -> ScreenLifecycle.dispatchAfterInit(event.getScreen()));

        // ScreenEvent.KeyPressed.Pre is Cancellable; the Predicate form
        // cancels when it returns true. ScreenInput.dispatch returns true
        // when a Trove subscriber consumed the key, matching the
        // setCanceled(true) shape used on the NeoForge side.
        Predicate<ScreenEvent.KeyPressed.Pre> screenKeyListener =
                event -> ScreenInput.dispatch(event.getScreen(), event.getInfo());
        ScreenEvent.KeyPressed.Pre.BUS.addListener(screenKeyListener);

        ServerAboutToStartEvent.BUS.addListener(
                event -> this.pathAccessor.onServerStarting(event.getServer()));
        ServerStartedEvent.BUS.addListener(
                event -> ServerLifecycle.dispatchServerStarted(event.getServer()));
        ServerStoppedEvent.BUS.addListener(
                event -> this.pathAccessor.onServerStopped());
    }
}
