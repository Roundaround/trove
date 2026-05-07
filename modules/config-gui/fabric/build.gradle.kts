// Trove SPEC §5.5: config-gui module. Editor screens for ModConfig.
// Depends on config, gui, and observables; transitively pulls core via config.

plugins {
    id("me.roundaround.allay")
}

allay {
    configureForLibrary()
}

sourceSets.main.get().java.srcDir(layout.projectDirectory.dir("../common/src/main/java"))
sourceSets.main.get().resources.srcDir(layout.projectDirectory.dir("../common/src/main/resources"))

dependencies {
    api(project(":trove-fabric-config"))
    api(project(":trove-fabric-gui"))
    api(project(":trove-fabric-observables"))
}
