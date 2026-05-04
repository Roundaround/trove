package me.roundaround.trove.gen;

// Trove SPEC §6.4 step 2 / Allay SPEC §5.4 step 2: this stub exists so Trove
// modules compile standalone. At a consumer's bundle time, Allay generates a
// real BundleInfo into the consumer's source set against the consumer mod's
// identity, and Shadow excludes this stub from the bundled output.
public final class BundleInfo {
    public static final String MOD_ID = "trove";
    public static final String GROUP_ID = "me.roundaround";
    public static final String VERSION = "5.0.0";
    public static final String MINECRAFT_VERSION = "26.1";
    public static final String FULL_VERSION = VERSION + "+" + MINECRAFT_VERSION;

    private BundleInfo() {
    }
}
