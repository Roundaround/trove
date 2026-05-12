// Trove SPEC §4.1 / §5.2: pure-Java module with no Mojang or loader references.
// The fabric, neoforge, and forge subprojects compile bytecode-identical
// content; all three exist only to satisfy the single-loader-per-consumer
// invariant (SPEC §3.5).

plugins {
    id("me.roundaround.allay")
}

allay {
    configureForLibrary()
}

sourceSets.main.get().java.srcDir(layout.projectDirectory.dir("../common/src/main/java"))
sourceSets.main.get().resources.srcDir(layout.projectDirectory.dir("../common/src/main/resources"))
