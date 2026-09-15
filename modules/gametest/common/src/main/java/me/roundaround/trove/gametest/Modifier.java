package me.roundaround.trove.gametest;

import java.util.Set;

/**
 * Keyboard modifier for a modifier-aware widget click —
 * {@link ClientTestContext#clickWidget(net.minecraft.client.gui.components.AbstractWidget, Set)}.
 * The bit values are the SDL {@code SDL_KMOD_*} masks MC 26.3 carries on a
 * {@code MouseButtonInfo} and reads back via {@code InputWithModifiers#hasControlDown()} etc.,
 * so the click event reports the modifier without holding a real key down.
 */
public enum Modifier {
    SHIFT(0x0003),
    CTRL(0x00C0),
    ALT(0x0300);

    final int bit;

    Modifier(int bit) {
        this.bit = bit;
    }

    /** OR the masks of {@code modifiers} into a single SDL modifier-bits int. */
    static int bits(Set<Modifier> modifiers) {
        int bits = 0;
        for (Modifier modifier : modifiers) {
            bits |= modifier.bit;
        }
        return bits;
    }
}
