package me.roundaround.trove.mixin;

import me.roundaround.trove.event.HudMessages;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastManager;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Feeds {@link HudMessages} for toasts. Client-only. */
@Mixin(ToastManager.class)
public abstract class ToastManagerMixin {
    @Inject(method = "addToast", at = @At("HEAD"))
    private void trove$dispatchToast(Toast toast, CallbackInfo ci) {
        if (!HudMessages.hasListeners()) {
            return;
        }
        String text = toast.getClass().getSimpleName();
        if (toast instanceof SystemToast) {
            Component title = ((SystemToastAccessor) toast).trove$getTitle();
            if (title != null) {
                text = title.getString();
            }
        }
        HudMessages.dispatch(HudMessages.Kind.TOAST, Component.literal(text));
    }
}
