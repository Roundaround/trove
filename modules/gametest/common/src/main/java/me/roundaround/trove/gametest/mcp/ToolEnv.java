package me.roundaround.trove.gametest.mcp;

import me.roundaround.trove.gametest.ClientMenu;
import me.roundaround.trove.gametest.ClientTestContext;
import me.roundaround.trove.gametest.ClientWorld;
import me.roundaround.trove.gametest.DriverAccess;
import me.roundaround.trove.gametest.screenshot.ScreenshotHarness;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;

import java.util.function.Function;

/** What a tool handler works with: the driver for the live client plus the bridge's settings. */
public final class ToolEnv {
    private final ClientTestContext context;
    private final ClientWorld world;
    private final McpSettings settings;
    private final java.util.Map<String, me.roundaround.trove.gametest.screenshot.ImageDiff.Cropped> baselines =
            new java.util.concurrent.ConcurrentHashMap<>();

    ToolEnv(ClientTestContext context, McpSettings settings) {
        this.context = context;
        this.world = DriverAccess.world(context);
        this.settings = settings;
    }

    public ClientTestContext context() {
        return this.context;
    }

    /** The in-world driver; its calls fail with a clear message when no world is loaded. */
    public ClientWorld world() {
        return this.world;
    }

    /** The in-world driver, after checking a world and player are actually up. */
    public ClientWorld requireWorld() {
        boolean inWorld = this.client(mc -> mc.level != null && mc.player != null);
        if (!inWorld) {
            throw ToolException.notInWorld();
        }
        return this.world;
    }

    /** The integrated server must be up: server-side reads and setters need it. */
    public void requireIntegratedServer() {
        this.requireWorld();
        if (!this.client(mc -> mc.getSingleplayerServer() != null)) {
            throw new ToolException("NO_INTEGRATED_SERVER", false,
                    "this needs a single-player world; the client is connected to a remote server");
        }
    }

    public ClientMenu requireMenu() {
        boolean open = this.client(mc -> mc.gui.screen() instanceof AbstractContainerScreen<?> && mc.player != null);
        if (!open) {
            throw new ToolException("NO_CONTAINER", false, "no container screen is open; call open_menu first");
        }
        return DriverAccess.menu(this.context);
    }

    public Screen requireScreen() {
        Screen screen = this.client(mc -> mc.gui.screen());
        if (screen == null) {
            throw ToolException.noScreen();
        }
        return screen;
    }

    public <T> T client(Function<Minecraft, T> fn) {
        return this.context.computeOnClient(fn);
    }

    public ScreenshotHarness screenshots() {
        return DriverAccess.screenshots(this.context);
    }

    /** Captures kept by {@code screenshot save_as}, for later comparison. */
    public java.util.Map<String, me.roundaround.trove.gametest.screenshot.ImageDiff.Cropped> baselines() {
        return this.baselines;
    }

    public boolean allowRemoteServers() {
        return this.settings.allowRemoteServers();
    }

    McpSettings settings() {
        return this.settings;
    }
}
