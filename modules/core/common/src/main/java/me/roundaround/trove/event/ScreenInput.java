package me.roundaround.trove.event;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

// Trove SPEC §5.1: keyboard/mouse hook at the Screen layer. Loader-side
// glue invokes dispatch(...) from a Screen-facing mixin (Fabric) or from
// NeoForge's ScreenEvent hook; consumer mods only ever call subscribe(...).
//
// References net.minecraft.client.gui.screens.Screen and
// net.minecraft.client.input.KeyEvent — both Mojang types and therefore
// loader-neutral per SPEC §2.1.
public final class ScreenInput {
    private static final List<Handler> HANDLERS = new CopyOnWriteArrayList<>();

    private ScreenInput() {
    }

    public static Subscription subscribe(Handler handler) {
        HANDLERS.add(handler);
        return () -> HANDLERS.remove(handler);
    }

    public static boolean dispatch(Screen screen, KeyEvent input) {
        for (Handler handler : HANDLERS) {
            if (handler.handle(screen, input)) {
                return true;
            }
        }
        return false;
    }

    @FunctionalInterface
    public interface Handler {
        boolean handle(Screen screen, KeyEvent input);
    }
}
