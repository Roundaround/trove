package me.roundaround.trove.gametest.neoforge;

import me.roundaround.trove.gametest.GameTestLauncher;
import me.roundaround.trove.gametest.mcp.McpBridge;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;

/**
 * NeoForge entrypoint for the {@code trovegametest} test-only mod. A real
 * {@code @Mod} so FML discovers it from the staged jar and runs it — the
 * opposite of trove-core (which is @Mod-less precisely so it is
 * NOT a discovered peer mod). The constructor runs at mod construction, before
 * {@code FMLClientSetupEvent} dispatches {@code ClientLifecycle.onStart}, so the
 * runner subscribes before the start signal fires. It hands off to
 * {@link GameTestLauncher#bootstrap()}, which self-guards on
 * {@code -Dtrove.gametest.run}.
 *
 * <p>The {@code modBus} / {@code container} are accepted only to give FML a
 * standard injectable constructor; arming itself needs neither.
 */
@Mod("trovegametest")
public final class GameTestNeoForgeEntrypoint {
    public GameTestNeoForgeEntrypoint(IEventBus modBus, ModContainer container) {
        GameTestLauncher.bootstrap();
        McpBridge.bootstrap();
    }
}
