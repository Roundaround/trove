package me.roundaround.trove.gametest.mixin;

import com.mojang.blaze3d.platform.Window;
import me.roundaround.trove.gametest.HandsOff;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Window.class)
public abstract class WindowMixin {
    // the game shows its window at the end of startup; showing it must not take focus
    @Inject(method = "<init>", at = @At("RETURN"))
    private void trove$openWithoutFocus(CallbackInfo ci) {
        if (HandsOff.ACTIVE) {
            GLFW.glfwSetWindowAttrib(((Window) (Object) this).handle(), GLFW.GLFW_FOCUS_ON_SHOW, GLFW.GLFW_FALSE);
        }
    }

    // the window opens unfocused; tests must not depend on where the user's focus is
    @Inject(method = "isFocused", at = @At("HEAD"), cancellable = true)
    private void trove$alwaysFocused(CallbackInfoReturnable<Boolean> cir) {
        if (HandsOff.ACTIVE) {
            cir.setReturnValue(true);
        }
    }
}
