// Trove SPEC §5.1: core holds loader-neutral abstractions
// (PathAccessor, Env, ClientLifecycle, ScreenInput) plus per-loader bootstrap
// glue. Fabric-side glue lives under me.roundaround.trove.fabric.* in this
// subproject — never on the public API surface (SPEC §2.1).

plugins {
    id("me.roundaround.allay")
}

allay {
    configureForLibrary()
}

sourceSets.main.get().java.srcDir(layout.projectDirectory.dir("../common/src/main/java"))
sourceSets.main.get().resources.srcDir(layout.projectDirectory.dir("../common/src/main/resources"))
