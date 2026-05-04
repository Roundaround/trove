// Trove SPEC §5.4: gui module. Public widgets reference only net.minecraft.client.gui.*.
// Whether NeoForge needs an accessor mixin for ScissorStack is determined at
// implementation time (SPEC §9 question 1).

plugins {
    id("me.roundaround.allay")
}

allay {
    configureForLibrary()
}

sourceSets.main.get().java.srcDir(layout.projectDirectory.dir("../common/src/main/java"))
sourceSets.main.get().resources.srcDir(layout.projectDirectory.dir("../common/src/main/resources"))
