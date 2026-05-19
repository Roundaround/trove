// Trove SPEC §3.1 / §4.1 / §5.4: loader-neutral gui module (TR-017,
// follow-on to TR-003). All bytecode references only net.minecraft.client.*
// + Mojang Brigadier + our own loader-neutral common surface; the mixin
// classes themselves (AbstractWidgetMixin, GuiGraphicsExtractorAccessor)
// target Mojang classes that are uniform across all three loaders in
// MC 26.1+.
//
// Mixin config registration in loader-neutral mode: the JAR ships
// `trove-gui.mixins.json` at the root with no per-loader manifest to
// reference it. Allay's LibraryMixinExtractor's TR-017 manifest-free
// path globs `*.mixins.json` at the JAR root and folds each into the
// consumer's manifest at bundle time.
//
// Interface-injection metadata (@InjectedInterface on LayoutElementExt)
// is read directly from the published JAR's bytecode by AL-018's scanner
// and folded into the consumer's manifest in the loader-appropriate
// format. No META-INF/interface_injections.json sidecars needed in the
// loader-neutral JAR.

plugins {
    id("me.roundaround.allay")
}

allay {
    configureForLoaderNeutralLibrary()
}

dependencies {
    api(project(":trove-common"))
}
