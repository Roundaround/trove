package me.roundaround.trove.gametest.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import me.roundaround.trove.gametest.HandsOff;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(InputConstants.class)
public abstract class InputConstantsMixin {
    @Inject(method = {"setupKeyboardCallbacks", "setupMouseCallbacks"}, at = @At("HEAD"), cancellable = true)
    private static void trove$dropRealInput(CallbackInfo ci) {
        if (HandsOff.ACTIVE) {
            ci.cancel();
        }
    }

    @Inject(method = "grabOrReleaseMouse", at = @At("HEAD"), cancellable = true)
    private static void trove$leaveCursorAlone(CallbackInfo ci) {
        if (HandsOff.ACTIVE) {
            ci.cancel();
        }
    }
}
