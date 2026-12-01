package me.roundaround.trove.event;

import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Fires when the HUD is asked to show a transient message: an action-bar line, a title or subtitle, or
 * a toast. Fires on the render thread at the moment the message is set, whether a mod, a command or the
 * server sent it. Toasts report their title text when they have one (system toasts), otherwise their
 * class name. Dispatched from Hud and ToastManager mixins in trove-common.
 */
public final class HudMessages {
    public enum Kind {
        ACTION_BAR, TITLE, SUBTITLE, TOAST
    }

    @FunctionalInterface
    public interface Listener {
        void onMessage(Kind kind, Component text);
    }

    private static final List<Listener> LISTENERS = new CopyOnWriteArrayList<>();

    private HudMessages() {
    }

    public static Subscription subscribe(Listener listener) {
        LISTENERS.add(listener);
        return () -> LISTENERS.remove(listener);
    }

    public static boolean hasListeners() {
        return !LISTENERS.isEmpty();
    }

    public static void dispatch(Kind kind, Component text) {
        if (text == null) {
            return;
        }
        for (Listener listener : LISTENERS) {
            listener.onMessage(kind, text);
        }
    }
}
