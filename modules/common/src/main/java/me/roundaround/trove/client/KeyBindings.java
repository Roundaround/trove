package me.roundaround.trove.client;

import net.minecraft.client.KeyMapping;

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
}
