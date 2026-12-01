package me.roundaround.trove.config.manage;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Every {@link ModConfigImpl} this mod has constructed, joined automatically. Held weakly, so the registry
 * never keeps a config alive, and nothing is walked until someone asks — the cost is one reference per
 * config. Tools that inspect or edit a mod's settings from outside its own code (the MCP bridge) start here.
 */
public final class ModConfigRegistry {
    private static final List<WeakReference<ModConfig>> CONFIGS = new CopyOnWriteArrayList<>();

    private ModConfigRegistry() {
    }

    static void register(ModConfig config) {
        CONFIGS.add(new WeakReference<>(config));
    }

    /** The live configs, in construction order. */
    public static List<ModConfig> all() {
        CONFIGS.removeIf(ref -> ref.get() == null);
        List<ModConfig> out = new ArrayList<>(CONFIGS.size());
        for (WeakReference<ModConfig> ref : CONFIGS) {
            ModConfig config = ref.get();
            if (config != null) {
                out.add(config);
            }
        }
        return out;
    }
}
