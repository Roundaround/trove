// Trove SPEC §3.1 / §4.1 / §5.3: loader-neutral config module (TR-003).
// Depends on :trove-common (PathAccessor interface, Env, Trove logger,
// LoggerOutputStream) and :trove-observables (Subject / Observable). Both
// deps are loader-neutral themselves, so config publishes a single JAR
// (me.roundaround:trove-config:V+MC) with no loader axis.
//
// Important: config used to api()-depend on the per-loader trove-{loader}-core
// JAR. The actual classes it imported from core were the loader-neutral
// surface (PathAccessor interface, Env, Trove); those moved to :trove-common
// in TR-003 step 1 (trove@dd24737), so the new dep edge points at common.
// core's per-loader bootstrap is pulled by the consumer mod via its own
// libBundle declaration when it wants the runtime PathAccessor / Env / event
// implementations actually installed.

plugins {
    id("me.roundaround.allay")
}

allay {
    configureForLoaderNeutralLibrary()
}

dependencies {
    api(project(":trove-common"))
    api(project(":trove-observables"))
}
