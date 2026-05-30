package me.roundaround.trove.fabric.mixin;

import me.roundaround.trove.event.ScreenLifecycle;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Screen.class)
public abstract class ScreenInitMixin {
    // Two injection points are required because Screen has two disjoint widget-build entry points.
    // First open routes through init(II)V; window/framebuffer resize routes through resize(II)V, which
    // calls repositionElements() -> rebuildWidgets() directly and never re-enters init(II)V. Vanilla's
    // rebuildWidgets() tears down all widgets via clearWidgets(), so without the resize hook our consumers'
    // afterInit-added widgets would be cleared on resize and never re-added. Hooking both at TAIL mirrors
    // NeoForge/Forge, which post ScreenEvent.Init.Post from rebuildWidgets() (and thus on resize too).
    @Inject(method = "init(II)V", at = @At("TAIL"))
    private void trove$afterInit(int width, int height, CallbackInfo ci) {
        ScreenLifecycle.dispatchAfterInit((Screen) (Object) this);
    }

    @Inject(method = "resize(II)V", at = @At("TAIL"))
    private void trove$afterResize(int width, int height, CallbackInfo ci) {
        ScreenLifecycle.dispatchAfterInit((Screen) (Object) this);
    }
}
