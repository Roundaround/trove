package me.roundaround.trove.client.gui.mixin;

import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;

@Mixin(Screen.class)
public interface ScreenWidgetAccessor {
    @Accessor("renderables")
    List<Renderable> trove$getRenderables();

    @Accessor("children")
    List<GuiEventListener> trove$getChildren();

    @Accessor("narratables")
    List<NarratableEntry> trove$getNarratables();
}
