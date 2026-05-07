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
    api(project(":trove-neoforge-config"))
    api(project(":trove-neoforge-gui"))
    api(project(":trove-neoforge-observables"))
}
