// trove-forge-gametest: the Forge face of the game-test harness.
// See modules/gametest/fabric/build.gradle.kts for the rationale.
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
sourceSets["main"].resources.srcDir(file("../common/src/main/resources"))

dependencies {
    // compileOnly, not api — see the Fabric module's comment: trove-common is
    // provided at test runtime by the consumer's relocated bundle, never
    // re-bundled here.
    compileOnly(project(":trove-common"))
    // The MCP config tool; loaded only when the consumer bundles these, so they stay compileOnly too.
    compileOnly(project(":trove-config"))
    compileOnly(project(":trove-config-gui"))
}
