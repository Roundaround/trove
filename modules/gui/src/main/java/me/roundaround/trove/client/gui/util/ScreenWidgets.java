package me.roundaround.trove.client.gui.util;

import me.roundaround.trove.client.gui.mixin.ScreenWidgetAccessor;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.screens.Screen;

import java.util.List;

public final class ScreenWidgets {
    private ScreenWidgets() {
    }

    public static <T extends GuiEventListener & Renderable & NarratableEntry> void addWidget(
            Screen screen, T widget) {
        ScreenWidgetAccessor accessor = (ScreenWidgetAccessor) screen;
        accessor.trove$getRenderables().add(widget);
        accessor.trove$getChildren().add(widget);
        accessor.trove$getNarratables().add(widget);
    }

    public static List<? extends Renderable> getWidgets(Screen screen) {
        return ((ScreenWidgetAccessor) screen).trove$getRenderables();
    }
}
