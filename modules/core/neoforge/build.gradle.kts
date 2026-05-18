// Trove SPEC §5.1: core is the per-loader bootstrap module — NeoForge
// @Mod entrypoint, NeoForgeEventBridge, NeoForgePathAccessor implementation.
// The loader-neutral abstractions core used to host moved to :trove-common
// under TR-003; this subproject now api()-depends on common for the
// interfaces it bootstraps.

plugins {
    id("me.roundaround.allay")
}

allay {
    configureForLibrary()
}

dependencies {
    api(project(":trove-common"))
}
