// Trove SPEC §5.1: core is the per-loader bootstrap module — exposes
// the static TroveForge.bootstrap(context) entry point plus
// ForgeEventBridge / ForgePathAccessor. Ships as a pure library
// (no @Mod, no mods.toml) so FML doesn't discover it as a peer mod on
// the consumer's classpath; the consumer's own @Mod constructor calls
// TroveForge.bootstrap(...) to wire Env / PathAccessor / event bridges.
// The loader-neutral abstractions core used to host moved to :trove-common
// under TR-003; this subproject now api()-depends on common for the
// interfaces it bootstraps.

plugins {
    id("me.roundaround.allay")
}

allay {
    configureForLibrary()
    archivesSuffix.set("")
}

dependencies {
    api(project(":trove-common"))
}
