package me.roundaround.trove.gametest.fabric;

import me.roundaround.trove.gametest.GameTestLauncher;
import me.roundaround.trove.gametest.mcp.McpBridge;
import net.fabricmc.api.ModInitializer;

/**
 * Fabric entrypoint for the {@code trovegametest} test-only mod. Discovered
 * via this module's hand-authored {@code fabric.mod.json}
 * (libraryMode → Allay's manifest patcher is off, so the committed manifest is
 * authoritative). {@link #onInitialize()} runs at mod construction — well
 * before the title screen dispatches {@code ClientLifecycle.onStart} — and
 * hands straight off to {@link GameTestLauncher#bootstrap()}, which self-guards
 * on {@code -Dtrove.gametest.run} and arms the client or server runner.
 *
 * <p>Under Allay's Option-B uniform shaded runs the whole gametest jar is
 * relocated into the consumer's namespace, so this class and the launcher
 * resolve against the consumer's relocated trove-core / trove-common.
 */
public final class GameTestFabricEntrypoint implements ModInitializer {
    @Override
    public void onInitialize() {
        GameTestLauncher.bootstrap();
        McpBridge.bootstrap();
    }
}
