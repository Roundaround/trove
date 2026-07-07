// Loader-neutral config module. Depends on :trove-common (PathAccessor
// interface, Env, Trove logger, LoggerOutputStream) and :trove-observables
// (Subject / Observable). Both deps are loader-neutral themselves, so config
// publishes a single JAR (me.roundaround:trove-config:V+MC) with no loader
// axis.
//
// Important: config used to api()-depend on the per-loader trove-{loader}-core
// JAR. The actual classes it imported from core were the loader-neutral surface
// (PathAccessor interface, Env, Trove); those moved to :trove-common
// (trove@dd24737), so the new dep edge points at common. core's per-loader
// bootstrap is pulled by the consumer mod via its own libBundle declaration
// when it wants the runtime PathAccessor / Env / event implementations
// actually installed.

plugins {
    id("me.roundaround.allay")
}

allay {
    loaderNeutralLibraryMode()
}

dependencies {
    api(project(":trove-common"))
    api(project(":trove-observables"))

    // Unit tests for ColorConfigOption's serialize/deserialize contract.
    testImplementation(platform("org.junit:junit-bom:5.11.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

// ConfigOption's surface references net.minecraft.network.chat.Component, so the
// patched-game classes must be on the test classpath — same mirroring as
// config-gui's test setup (test scopes don't inherit compileOnly/runtimeOnly).
configurations.named("testCompileClasspath") {
    extendsFrom(configurations.getByName("compileOnly"))
}
configurations.named("testRuntimeClasspath") {
    extendsFrom(configurations.getByName("compileOnly"))
    extendsFrom(configurations.getByName("runtimeOnly"))
}

tasks.named<Test>("test") {
    useJUnitPlatform()
}
