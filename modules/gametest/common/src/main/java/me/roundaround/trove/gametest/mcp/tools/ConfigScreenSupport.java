package me.roundaround.trove.gametest.mcp.tools;

import me.roundaround.trove.client.gui.screen.ConfigScreen;
import me.roundaround.trove.client.gui.widget.config.ControlRegistry;
import me.roundaround.trove.config.manage.ModConfig;
import me.roundaround.trove.config.option.ConfigOption;
import me.roundaround.trove.gametest.mcp.ToolException;
import net.minecraft.client.Minecraft;

import java.util.List;

/** Opens a mod's Trove config screen; separate from ConfigSupport because trove-config-gui is optional too. */
final class ConfigScreenSupport {
    private ConfigScreenSupport() {
    }

    /** Throws NoClassDefFoundError when trove-config-gui is not bundled. */
    static void probe() {
        ConfigScreen.class.getName();
    }

    /**
     * Opens the generic Trove config screen, after checking every option has a control: a missing one
     * makes Trove panic, which exits the game.
     */
    static void open(Minecraft mc, String mod, List<ModConfig> configs) {
        for (ModConfig config : configs) {
            for (List<ConfigOption<?>> group : config.getByGroupWithGuiControl().values()) {
                for (ConfigOption<?> option : group) {
                    if (!hasControl(option)) {
                        throw new ToolException("NO_CONTROL", false, "the generic config screen has no control for "
                                + option.getClass().getSimpleName() + " (" + option.getPath().toString(".")
                                + "); the mod registers it in its own screen class, so open that screen the way a "
                                + "player would (Mod Menu or the mods list)");
                    }
                }
            }
        }
        mc.setScreenAndShow(new ConfigScreen(mc.gui.screen(), mod, configs));
    }

    private static <D> boolean hasControl(ConfigOption<D> option) {
        try {
            ControlRegistry.getControlFactory(option);
            return true;
        } catch (ControlRegistry.NotRegisteredException e) {
            return false;
        }
    }
}
