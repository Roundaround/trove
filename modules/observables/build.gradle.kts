// Trove SPEC §3.1 / §4.1 / §5.2: loader-neutral observables module (TR-003).
// Pure Java — zero net.minecraft / com.mojang imports — so this module
// publishes a single JAR (me.roundaround:trove-observables:V+MC) without
// any loader axis at all.

plugins {
    id("me.roundaround.allay")
}

allay {
    configureForLoaderNeutralLibrary()
}
