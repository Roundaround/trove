package me.roundaround.trove.mixin;

import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;

/** Exposes a system toast's title for {@link me.roundaround.trove.event.HudMessages}. Client-only. */
@Mixin(SystemToast.class)
public interface SystemToastAccessor {
    @Accessor("titleLines")
    List<FormattedCharSequence> trove$getTitleLines();
}
