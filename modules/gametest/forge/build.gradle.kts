// trove-forge-gametest (AL-051 / TR-026): the Forge face of the game-test
// harness. See modules/gametest/fabric/build.gradle.kts for the rationale.
// A real @Mod + mods.toml so FML discovers it from the staged jar (trove-core
// stays @Mod-less; the test mod must NOT).

plugins {
    id("me.roundaround.allay")
}

allay {
    libraryMode()
    archivesSuffix.set("")
}

sourceSets["main"].java.srcDir(file("../common/src/main/java"))

dependencies {
    // compileOnly, not api — see the Fabric module's comment: trove-common is
    // provided at test runtime by the consumer's relocated bundle, never
    // re-bundled here.
    compileOnly(project(":trove-common"))
}
