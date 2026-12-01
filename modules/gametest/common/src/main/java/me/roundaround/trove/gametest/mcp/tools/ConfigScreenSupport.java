package me.roundaround.trove.gametest.mcp.tools;

import me.roundaround.trove.client.gui.screen.ConfigScreen;
import me.roundaround.trove.config.manage.ModConfig;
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

    static void open(Minecraft mc, String mod, List<ModConfig> configs) {
        mc.setScreenAndShow(new ConfigScreen(mc.gui.screen(), mod, configs));
    }
}
