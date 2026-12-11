package me.roundaround.trove.gametest.mixin;

import me.roundaround.trove.gametest.HandsOff;
import net.minecraft.client.MouseHandler;
import org.lwjgl.sdl.SDLMouse;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {
    // reads the real cursor, which would overwrite the position the test placed
    @Inject(method = "resyncMousePosition", at = @At("HEAD"), cancellable = true)
    private void trove$keepTrackedPosition(CallbackInfo ci) {
        if (HandsOff.ACTIVE) {
            ci.cancel();
        }
    }

    @Redirect(
            method = "onInputTypeChanged",
            at = @At(value = "INVOKE", target = "Lorg/lwjgl/sdl/SDLMouse;SDL_HideCursor()Z")
    )
    private boolean trove$hideCursor() {
        return HandsOff.ACTIVE || SDLMouse.SDL_HideCursor();
    }

    @Redirect(
            method = "onInputTypeChanged",
            at = @At(value = "INVOKE", target = "Lorg/lwjgl/sdl/SDLMouse;SDL_ShowCursor()Z")
    )
    private boolean trove$showCursor() {
        return HandsOff.ACTIVE || SDLMouse.SDL_ShowCursor();
    }
}
