// Trove SPEC §3.1 / §4.1 / §5.0: workspace-wide loader-neutral library
// subproject (TR-003). Publishes me.roundaround:trove-common:V+MC as a
// single JAR — no per-loader axis, no Fabric / NeoForge / Forge subdirs.
// Holds the cross-cutting surface every other module references but no
// loader binds to (Env, Trove, PathAccessor interface, event interfaces,
// LoggerOutputStream, BundleInfo stub).
//
// `loaderNeutralLibraryMode()` is the documentation-side declaration;
// the actual mode-switch in Allay's apply() reads `loader_neutral=true` from
// gradle.properties (apply() runs before this DSL block). See Allay SPEC §4.5.

plugins {
    id("me.roundaround.allay")
}

allay {
    loaderNeutralLibraryMode()
}

dependencies {
    // ResourcePackProfileMixin uses MixinExtras' @WrapOperation — a *composable*
    // injector. This is mandatory, not a style choice: Allay bundles Trove into
    // each consumer under a relocated namespace, so when two Trove consumers run
    // together two copies of that mixin both apply to the same vanilla
    // Pack.readPackMetadata. A plain @Redirect is exclusive and the second copy
    // crashes the game at pack load (see the mixin's header); @WrapOperation
    // stacks. MixinExtras ships inside every loader's mixin runtime (Fabric
    // loader, NeoForge, Forge), so it is compileOnly here — never bundled into
    // the published JAR, never leaked into the POM (SPEC §5.3.1). Pinned to
    // 0.4.0, the version Trove's oldest supported loader (Fabric 0.16.0) bundles:
    // MixinExtras requires compiled-version <= runtime-version, and a 0.4.0 floor
    // is satisfied on every loader Trove targets (NeoForge / Forge ship 0.5.x).
    compileOnly("io.github.llamalad7:mixinextras-common:0.4.0")
}
