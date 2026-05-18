package me.roundaround.trove.env;

import org.jetbrains.annotations.Nullable;

// Trove SPEC §5.1: loader-neutral runtime-side enum. Replaces every
// EnvType / Dist reference downstream. Loader bootstrap calls bootstrap()
// once at mod init; consumers see only Env.current().
public enum Env {
    CLIENT,
    SERVER;

    @Nullable
    private static volatile Env current;

    public static Env current() {
        Env env = current;
        if (env == null) {
            throw new IllegalStateException(
                    "Env.current() called before Env.bootstrap(...). The loader-side core "
                            + "module is responsible for bootstrap; consumers should not call it.");
        }
        return env;
    }

    public static void bootstrap(Env env) {
        current = env;
    }
}
