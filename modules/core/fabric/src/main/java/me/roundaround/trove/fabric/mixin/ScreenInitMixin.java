package me.roundaround.trove.fabric.mixin;

import me.roundaround.trove.event.ScreenLifecycle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Screen.class)
public abstract class ScreenInitMixin {
    @Inject(method = "init(Lnet/minecraft/client/Minecraft;II)V", at = @At("TAIL"))
    private void trove$afterInit(Minecraft client, int width, int height, CallbackInfo ci) {
        ScreenLifecycle.dispatchAfterInit((Screen) (Object) this);
    }
}
