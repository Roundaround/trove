package me.roundaround.trove.mixin;

import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Sets the cursor position {@link MouseHandler} tracks, in window coordinates. Screens read hover state
 * from it every frame, and vanilla only updates it from real OS motion events, so driving a pointer
 * without a physical mouse needs a setter. Client-only; see {@code trove-common.mixins.json}.
 */
@Mixin(MouseHandler.class)
public interface MouseHandlerAccessor {
    @Accessor("xpos")
    void trove$setXpos(double xpos);

    @Accessor("ypos")
    void trove$setYpos(double ypos);
}
