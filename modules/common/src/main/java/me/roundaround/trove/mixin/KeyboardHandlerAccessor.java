package me.roundaround.trove.mixin;

import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Reaches {@link KeyboardHandler}'s private input entry points, the path real key presses take. Client-only. */
@Mixin(KeyboardHandler.class)
public interface KeyboardHandlerAccessor {
    @Invoker("keyPress")
    void trove$keyPress(long handle, int action, KeyEvent event);

    @Invoker("charTyped")
    void trove$charTyped(long handle, CharacterEvent event);
}
