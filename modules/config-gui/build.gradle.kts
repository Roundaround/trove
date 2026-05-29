// Trove SPEC §3.1 / §4.1 / §5.5: loader-neutral config-gui module
// (TR-017, follow-on to TR-003). Once `gui` collapsed to a single
// loader-neutral JAR (trove@6a60037), config-gui's only per-loader
// edge was gone — it now publishes as a single loader-neutral JAR
// (me.roundaround:trove-config-gui:V+MC) too.
//
// No mixins of its own (Allay's LibraryMixinExtractor manifest-free
// path would find nothing to discover), no @InjectedInterface
// annotations (Allay's bytecode scanner would surface nothing
// either), no loader manifest. Pure layout / widget code referencing
// other Trove modules' surfaces + Mojang client APIs.

plugins {
    id("me.roundaround.allay")
}

allay {
    loaderNeutralLibraryMode()
}

dependencies {
    api(project(":trove-common"))
    api(project(":trove-config"))
    api(project(":trove-gui"))
    api(project(":trove-observables"))

    // Unit test for the pure tooltip-line builder (TR config-gui descriptions).
    testImplementation(platform("org.junit:junit-bom:5.11.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

// The pure buildTooltipLines test constructs net.minecraft.network.chat.Component,
// so the patched-game classes (wired by Allay onto compileOnly/runtimeOnly via
// the `minecraft` config + the patched client JAR, AL-015) must also be on the
// test classpath. Test source configurations don't inherit main's compileOnly /
// runtimeOnly, so mirror them onto the test scopes here.
configurations.named("testCompileClasspath") {
    extendsFrom(configurations.getByName("compileOnly"))
}
configurations.named("testRuntimeClasspath") {
    // compileOnly carries the patched client JAR (Component et al., AL-015);
    // runtimeOnly carries the raw client + Mojang libs. The test needs both at
    // runtime to load Component.
    extendsFrom(configurations.getByName("compileOnly"))
    extendsFrom(configurations.getByName("runtimeOnly"))
}

tasks.named<Test>("test") {
    useJUnitPlatform()
}
