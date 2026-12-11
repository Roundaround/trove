package me.roundaround.trove.gametest.mixin;

import com.mojang.blaze3d.platform.SDLEventHandler;
import me.roundaround.trove.gametest.HandsOff;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SDLEventHandler.class)
public abstract class SDLEventHandlerMixin {
    @Inject(
            method = {
                    "handleKeyEvent", "handleTextInputEvent", "handleTextEditingEvent", "handleMouseMotionEvent",
                    "handleMouseButtonEvent", "handleMouseWheelEvent", "handleDropFileEvent", "handleDropBeginEvent",
                    "handleDropCompleteEvent"
            }, at = @At("HEAD"), cancellable = true
    )
    private void trove$dropRealInput(CallbackInfo ci) {
        if (HandsOff.ACTIVE) {
            ci.cancel();
        }
    }
}
