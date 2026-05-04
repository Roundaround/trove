// Trove SPEC §5.4: gui module. Public widgets reference only net.minecraft.client.gui.*.
// Fabric-side accessor mixin (GuiGraphicsExtractorAccessor) lives under
// me.roundaround.trove.fabric.mixin.* in this subproject.

plugins {
    id("me.roundaround.allay")
}

allay {
    configureForLibrary()
}

sourceSets.main.get().java.srcDir(layout.projectDirectory.dir("../common/src/main/java"))
sourceSets.main.get().resources.srcDir(layout.projectDirectory.dir("../common/src/main/resources"))
