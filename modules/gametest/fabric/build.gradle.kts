// trove-fabric-gametest: the Fabric face of the game-test harness. Under
// Allay's Option-B uniform shaded dev/test runs the consumer and its bundled
// Trove run RELOCATED, so the harness can no longer be reached by trove-core's
// old reflective hop — it ships as its OWN loader-discoverable, test-only mod
// (hand-authored fabric.mod.json + a thin ModInitializer) that Allay relocates
// into the consumer namespace and stages into run/mods.
//
// The loader-neutral runner/driver classes (GameTestLauncher, ClientTestRunner,
// ServerTestRunner, ClientWorld, …) live in the shared modules/gametest/common
// tree and are compiled into each loader jar via the srcDir below; only the
// entrypoint here carries loader imports.

plugins {
    id("me.roundaround.allay")
}

allay {
    libraryMode()
    archivesSuffix.set("")
}

// CommonSourcesConfigurator only auto-attaches common/ for Gradle-nested
// umbrellas; Trove's subprojects are flat under root (projectDir is set
// explicitly in settings.gradle.kts), so wire the shared source root by hand.
sourceSets["main"].java.srcDir(file("../common/src/main/java"))
sourceSets["main"].resources.srcDir(file("../common/src/main/resources"))

dependencies {
    // ClientLifecycle / ServerLifecycle / KeyBindings + the KeyMappingAccessor
    // mixin accessor live in trove-common. compileOnly (NOT api): trove-common
    // must NOT enter this test mod's runtime/POM — at test runtime the
    // consumer's bundled (relocated) trove-common provides those classes, and a
    // second relocated copy here would split ClientLifecycle's static dispatch
    // state and silently drop the runner's onStart subscription. The consumer's
    // gametest source set still sees trove-common via libBundle on its own
    // compile classpath.
    compileOnly(project(":trove-common"))
    // The MCP config tool; loaded only when the consumer bundles these, so they stay compileOnly too.
    compileOnly(project(":trove-config"))
    compileOnly(project(":trove-config-gui"))

    // Unit tests for the pure golden-screenshot compare engine (ImageDiff and
    // friends, shared common source). One loader's test task suffices — the
    // classes under test carry no loader or Minecraft imports.
    testImplementation(platform("org.junit:junit-bom:5.11.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    // The MCP endpoint tests need Gson, which the game provides at runtime; same version as MC 26.3 ships.
    testImplementation("com.google.code.gson:gson:2.14.0")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.named<Test>("test") {
    useJUnitPlatform()
}
