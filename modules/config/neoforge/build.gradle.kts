// Trove SPEC §5.3: config module. Depends on core (PathAccessor, Env) and
// observables (Subject/Observable). api(...) so consumers see the surface
// transitively per Trove SPEC §3.4.

plugins {
    id("me.roundaround.allay")
}

allay {
    configureForLibrary()
}

sourceSets.main.get().java.srcDir(layout.projectDirectory.dir("../common/src/main/java"))
sourceSets.main.get().resources.srcDir(layout.projectDirectory.dir("../common/src/main/resources"))

dependencies {
    api(project(":modules:core:neoforge"))
    api(project(":modules:observables:neoforge"))
}
