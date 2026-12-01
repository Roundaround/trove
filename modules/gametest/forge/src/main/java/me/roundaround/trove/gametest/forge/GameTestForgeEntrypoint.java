package me.roundaround.trove.gametest.forge;

import me.roundaround.trove.gametest.GameTestLauncher;
import me.roundaround.trove.gametest.mcp.McpBridge;
import net.minecraftforge.fml.common.Mod;

/**
 * Forge entrypoint for the {@code trovegametest} test-only mod. A real
 * {@code @Mod} so FML discovers it from the staged jar and runs
 * it — the opposite of trove-core (which is @Mod-less precisely so it is NOT a
 * discovered peer mod). The no-arg constructor runs at mod construction, before
 * {@code FMLClientSetupEvent} dispatches {@code ClientLifecycle.onStart}, so the
 * runner subscribes before the start signal fires. It hands off to
 * {@link GameTestLauncher#bootstrap()}, which self-guards on
 * {@code -Dtrove.gametest.run}.
 */
@Mod("trovegametest")
public final class GameTestForgeEntrypoint {
    public GameTestForgeEntrypoint() {
        GameTestLauncher.bootstrap();
        McpBridge.bootstrap();
    }
}
