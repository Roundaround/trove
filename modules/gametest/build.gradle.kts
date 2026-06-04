// Trove loader-neutral game-test module (TR-024). The runtime counterpart to
// Allay's game-test build infra (Allay SPEC §5.22): the in-game driver/utility
// API the consumer's @ClientGameTest / @ServerGameTest classes are written
// against, the client test runner (a dedicated test thread marshaling onto the
// render thread), and the headless server runner over vanilla GameTestServer.
//
// References only Mojang client/server classes (uniform across all three
// loaders in MC 26.1+) plus trove-common's loader-neutral client primitives
// (ClientLifecycle / KeyBindings). No loader imports — startup is kicked off by
// a guarded reflective hook in trove-core's per-loader bootstrap (fires only
// when -Dtrove.gametest.run is set). Declared by consumers on the gametest-scope
// configuration (gametestImplementation), NEVER libBundle, so it is never shaded
// into the shipped mod jar.

plugins {
    id("me.roundaround.allay")
}

allay {
    loaderNeutralLibraryMode()
}

dependencies {
    // ClientLifecycle.onTick / onStart (the tick + start signals the client
    // test thread waits on) and KeyBindings live in trove-common. Compile
    // against them here; at test runtime the consumer's unrelocated libBundle
    // trove-common provides the same classes (Fabric / NeoForge dev launches).
    api(project(":trove-common"))
}
