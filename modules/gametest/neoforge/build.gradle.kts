// trove-neoforge-gametest: the NeoForge face of the game-test harness.
// See modules/gametest/fabric/build.gradle.kts for the rationale.
// Unlike trove-core (deliberately @Mod-less so it isn't a discovered peer mod),
// the gametest mod MUST be discovered so it self-arms without trove-core
// reflecting into it — hence a real @Mod + neoforge.mods.toml here.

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
