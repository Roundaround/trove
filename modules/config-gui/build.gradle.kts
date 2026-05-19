// Trove SPEC §3.1 / §4.1 / §5.5: loader-neutral config-gui module
// (TR-017, follow-on to TR-003). Once `gui` collapsed to a single
// loader-neutral JAR (trove@6a60037), config-gui's only per-loader
// edge was gone — it now publishes as a single loader-neutral JAR
// (me.roundaround:trove-config-gui:V+MC) too.
//
// No mixins of its own (Allay's LibraryMixinExtractor manifest-free
// path would find nothing to discover), no @InjectedInterface
// annotations (AL-018's bytecode scanner would surface nothing
// either), no loader manifest. Pure layout / widget code referencing
// other Trove modules' surfaces + Mojang client APIs.

plugins {
    id("me.roundaround.allay")
}

allay {
    configureForLoaderNeutralLibrary()
}

dependencies {
    api(project(":trove-common"))
    api(project(":trove-config"))
    api(project(":trove-gui"))
    api(project(":trove-observables"))
}
