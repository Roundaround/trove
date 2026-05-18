// Trove SPEC §3.1 / §4.1 / §5.0: workspace-wide loader-neutral library
// subproject (TR-003). Publishes me.roundaround:trove-common:V+MC as a
// single JAR — no per-loader axis, no Fabric / NeoForge / Forge subdirs.
// Holds the cross-cutting surface every other module references but no
// loader binds to (Env, Trove, PathAccessor interface, event interfaces,
// LoggerOutputStream, BundleInfo stub).
//
// `configureForLoaderNeutralLibrary()` is the documentation-side declaration;
// the actual mode-switch in Allay's apply() reads `loader_neutral=true` from
// gradle.properties (apply() runs before this DSL block). See Allay SPEC §4.5.

plugins {
    id("me.roundaround.allay")
}

allay {
    configureForLoaderNeutralLibrary()
}
