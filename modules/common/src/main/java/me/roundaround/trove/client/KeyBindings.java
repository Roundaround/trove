package me.roundaround.trove.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.Window;
import me.roundaround.trove.mixin.KeyMappingAccessor;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

public final class KeyBindings {
    private static final List<KeyMapping> PENDING = new CopyOnWriteArrayList<>();
    private static volatile Bridge bridge;

    private KeyBindings() {
    }

    @FunctionalInterface
    public interface Bridge {
        void onRegister(KeyMapping keyMapping);
    }

    public static KeyMapping register(KeyMapping keyMapping) {
        PENDING.add(keyMapping);
        Bridge current = bridge;
        if (current != null) {
            current.onRegister(keyMapping);
        }
        return keyMapping;
    }

    public static List<KeyMapping> pending() {
        return List.copyOf(PENDING);
    }

    public static void bootstrap(Bridge impl) {
        Objects.requireNonNull(impl, "impl");
        bridge = impl;
        for (KeyMapping km : PENDING) {
            impl.onRegister(km);
        }
    }

    /**
     * Whether {@code keyMapping}'s bound key is physically held down right now, polled straight from
     * GLFW. Unlike {@link KeyMapping#isDown()}, this stays correct while a {@code Screen} (e.g. a
     * container/inventory screen) is open — vanilla stops updating the keybind's pressed flag in that
     * state — which makes it the right primitive for "hold this key to reveal something" behaviour
     * inside a GUI. Returns {@code false} for an unbound key, for a non-keyboard binding (mouse
     * buttons fall back to {@link KeyMapping#isDown()}), or before the game window exists.
     */
    public static boolean isHeld(KeyMapping keyMapping) {
        if (keyMapping == null) {
            return false;
        }

        InputConstants.Key key = ((KeyMappingAccessor) (Object) keyMapping).trove$getKey();
        if (key == null || key.equals(InputConstants.UNKNOWN)) {
            return false;
        }
        if (key.getType() != InputConstants.Type.KEYSYM) {
            // GLFW polling here is keyboard-only; mouse-button bindings have no screen-safe poll, so
            // fall back to the keybind's own flag (best-effort, accurate outside screens).
            return keyMapping.isDown();
        }

        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null) {
            return false;
        }
        Window window = minecraft.getWindow();
        if (window == null) {
            return false;
        }
        return InputConstants.isKeyDown(window, key.getValue());
    }
}
