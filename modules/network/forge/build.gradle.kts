// Trove SPEC §5.6: network references only Mojang's PacketCodec types.
// All three loader subprojects compile bytecode-identical content (SPEC §3.5).

plugins {
    id("me.roundaround.allay")
}

allay {
    configureForLibrary()
}

sourceSets.main.get().java.srcDir(layout.projectDirectory.dir("../common/src/main/java"))
sourceSets.main.get().resources.srcDir(layout.projectDirectory.dir("../common/src/main/resources"))
