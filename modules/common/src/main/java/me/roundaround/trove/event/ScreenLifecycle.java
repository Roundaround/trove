package me.roundaround.trove.event;

import net.minecraft.client.gui.screens.Screen;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

public final class ScreenLifecycle {
    private static final List<AfterInitListener> AFTER_INIT_LISTENERS = new CopyOnWriteArrayList<>();

    private ScreenLifecycle() {
    }

    public static Subscription afterInit(AfterInitListener listener) {
        AFTER_INIT_LISTENERS.add(listener);
        return () -> AFTER_INIT_LISTENERS.remove(listener);
    }

    public static void dispatchAfterInit(Screen screen) {
        for (AfterInitListener listener : AFTER_INIT_LISTENERS) {
            listener.onScreenAfterInit(screen);
        }
    }

    @FunctionalInterface
    public interface AfterInitListener {
        void onScreenAfterInit(Screen screen);
    }
}
