// Trove SPEC §4.1 / §5.2: pure-Java module with no Mojang or loader references.
// The fabric and neoforge subprojects compile bytecode-identical content; both
// exist only to satisfy the single-loader-per-consumer invariant (SPEC §3.5).
//
// NeoForge for MC 26.1+ isn't published yet, so this subproject runs with
// allay_disabled=true (gradle.properties). When disabled, Allay applies
// java-library only and skips every configurator — including the `allay`
// extension. The `allay { configureForLibrary() }` block is therefore omitted
// here; restore it when NeoForge 26.x ships and the property is removed.

plugins {
    id("me.roundaround.allay")
}

sourceSets.main.get().java.srcDir(layout.projectDirectory.dir("../common/src/main/java"))
sourceSets.main.get().resources.srcDir(layout.projectDirectory.dir("../common/src/main/resources"))
