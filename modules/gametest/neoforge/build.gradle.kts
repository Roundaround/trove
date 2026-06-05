// trove-neoforge-gametest (AL-051 / TR-026): the NeoForge face of the game-test
// harness. See modules/gametest/fabric/build.gradle.kts for the rationale.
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

dependencies {
    // compileOnly, not api — see the Fabric module's comment: trove-common is
    // provided at test runtime by the consumer's relocated bundle, never
    // re-bundled here.
    compileOnly(project(":trove-common"))
}
