package me.roundaround.trove.gametest;

import com.mojang.blaze3d.platform.InputConstants;

/** A mouse button for the pointer helpers on {@link ClientTestContext}, mapped to this Minecraft version's button codes. */
public enum MouseButton {
    LEFT(InputConstants.MOUSE_BUTTON_LEFT),
    RIGHT(InputConstants.MOUSE_BUTTON_RIGHT),
    MIDDLE(InputConstants.MOUSE_BUTTON_MIDDLE);

    final int code;

    MouseButton(int code) {
        this.code = code;
    }
}
