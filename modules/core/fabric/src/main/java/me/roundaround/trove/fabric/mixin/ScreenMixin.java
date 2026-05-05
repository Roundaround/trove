package me.roundaround.trove.fabric.mixin;

import me.roundaround.trove.event.ScreenInput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Screen.class)
public abstract class ScreenMixin {
    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void trove$keyPressed(KeyEvent input, CallbackInfoReturnable<Boolean> info) {
        if (ScreenInput.dispatch((Screen) (Object) this, input)) {
            info.setReturnValue(true);
        }
    }
}
