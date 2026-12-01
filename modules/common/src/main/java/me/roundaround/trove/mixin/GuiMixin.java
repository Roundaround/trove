package me.roundaround.trove.mixin;

import me.roundaround.trove.event.HudMessages;
import net.minecraft.client.gui.Gui;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Feeds {@link HudMessages} for action-bar lines and titles; on 26.1 they live on Gui. Client-only. */
@Mixin(Gui.class)
public abstract class GuiMixin {
    @Inject(method = "setOverlayMessage", at = @At("HEAD"))
    private void trove$dispatchOverlayMessage(Component string, boolean animate, CallbackInfo ci) {
        if (HudMessages.hasListeners()) {
            HudMessages.dispatch(HudMessages.Kind.ACTION_BAR, string);
        }
    }

    @Inject(method = "setTitle", at = @At("HEAD"))
    private void trove$dispatchTitle(Component title, CallbackInfo ci) {
        if (HudMessages.hasListeners()) {
            HudMessages.dispatch(HudMessages.Kind.TITLE, title);
        }
    }

    @Inject(method = "setSubtitle", at = @At("HEAD"))
    private void trove$dispatchSubtitle(Component subtitle, CallbackInfo ci) {
        if (HudMessages.hasListeners()) {
            HudMessages.dispatch(HudMessages.Kind.SUBTITLE, subtitle);
        }
    }
}
