package me.roundaround.trove.gametest;

import java.util.Set;

/**
 * Keyboard modifier for a modifier-aware widget click —
 * {@link ClientTestContext#clickWidget(net.minecraft.client.gui.components.AbstractWidget, Set)}.
 * The bit values are the GLFW {@code GLFW_MOD_*} masks MC 26.1 carries on a
 * {@code MouseButtonInfo} and reads back via {@code InputWithModifiers#hasControlDown()} etc.,
 * so the click event reports the modifier without holding a real key down.
 */
public enum Modifier {
    SHIFT(1),
    CTRL(2),
    ALT(4);

    final int bit;

    Modifier(int bit) {
        this.bit = bit;
    }

    /** OR the masks of {@code modifiers} into a single GLFW modifier-bits int. */
    static int bits(Set<Modifier> modifiers) {
        int bits = 0;
        for (Modifier modifier : modifiers) {
            bits |= modifier.bit;
        }
        return bits;
    }
}
