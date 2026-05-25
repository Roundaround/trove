// Trove SPEC §5.1: core is the per-loader bootstrap module — Fabric
// entrypoint, mixin classes, FabricPathAccessor implementation. The
// loader-neutral abstractions core used to host (PathAccessor interface,
// Env, ClientLifecycle, ScreenInput, Subscription, Trove logger holder,
// LoggerOutputStream, BundleInfo stub) moved to :trove-common under TR-003;
// this subproject now api()-depends on common for the interfaces it
// bootstraps.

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
