package me.roundaround.trove.mixin;

import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Sets the cursor position {@link MouseHandler} tracks, in window coordinates, and reaches its private input
 * entry points. Screens read hover state from the position every frame, and vanilla only updates it from real
 * OS events, so driving a pointer without a physical mouse needs both. Client-only.
 */
@Mixin(MouseHandler.class)
public interface MouseHandlerAccessor {
    @Accessor("xpos")
    void trove$setXpos(double xpos);

    @Accessor("ypos")
    void trove$setYpos(double ypos);

    @Invoker("onButton")
    void trove$onButton(long handle, MouseButtonInfo button, int action);

    @Invoker("onScroll")
    void trove$onScroll(long handle, double xoffset, double yoffset);
}
