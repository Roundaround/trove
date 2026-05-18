// Trove SPEC §5.5: config-gui module. Editor screens for ModConfig.
// Depends on config (loader-neutral after TR-003), gui (per-loader), and
// observables (loader-neutral after TR-003). Pulls common transitively
// via config. config-gui stays per-loader because it transitively depends
// on gui's per-loader resources (mixins, interface_injections sidecars).

plugins {
    id("me.roundaround.allay")
}

allay {
    configureForLibrary()
}

sourceSets.main.get().java.srcDir(layout.projectDirectory.dir("../common/src/main/java"))
sourceSets.main.get().resources.srcDir(layout.projectDirectory.dir("../common/src/main/resources"))

dependencies {
    api(project(":trove-config"))
    api(project(":trove-neoforge-gui"))
    api(project(":trove-observables"))
}
