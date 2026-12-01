package me.roundaround.trove.mixin;

import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Exposes a system toast's title for {@link me.roundaround.trove.event.HudMessages}. Client-only. */
@Mixin(SystemToast.class)
public interface SystemToastAccessor {
    @Accessor("title")
    Component trove$getTitle();
}
