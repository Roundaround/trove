package me.roundaround.trove;

import me.roundaround.trove.gen.BundleInfo;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

// Trove SPEC §5.1: module-level entry holding the shared Logger and version
// constants. Loader-neutral by construction — no `implements ModInitializer`,
// no FabricLoader reference. Loader-side bootstrap lives in
// me.roundaround.trove.fabric.* / me.roundaround.trove.neoforge.*.
public final class Trove {
    public static final Logger LOGGER = LogManager.getLogger("trove");

    public static final String MOD_ID = BundleInfo.MOD_ID;
    public static final String GROUP_ID = BundleInfo.GROUP_ID;
    public static final String VERSION = BundleInfo.VERSION;
    public static final String MINECRAFT_VERSION = BundleInfo.MINECRAFT_VERSION;
    public static final String FULL_VERSION = BundleInfo.FULL_VERSION;

    private Trove() {
    }
}
