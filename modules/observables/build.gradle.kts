// Loader-neutral observables module.
// Pure Java — zero net.minecraft / com.mojang imports — so this module
// publishes a single JAR (me.roundaround:trove-observables:V+MC) without
// any loader axis at all.

plugins {
    id("me.roundaround.allay")
}

allay {
    loaderNeutralLibraryMode()
}
