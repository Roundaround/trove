package me.roundaround.trove.forge.mixin;

import me.roundaround.trove.event.ClientLifecycle;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Drives {@link ClientLifecycle#dispatchTick()} from {@code Minecraft#tick}, mirroring the
 * Fabric core {@code MinecraftMixin}.
 *
 * <p>The Forge bridge previously fed the per-tick dispatch from
 * {@code TickEvent.ClientTickEvent.Post.BUS.addListener(...)} (eventbus 7). In the dev /
 * game-test launch that listener never fired — {@code EventBusImpl.post} dispatched through a
 * compiled invoker that did not include the construction-time listener — so every
 * {@link ClientLifecycle#onTick} subscriber (including the client game-test driver's tick
 * counter) starved and every tick-based wait blocked to its deadline. {@code Minecraft#tick}
 * runs every client tick regardless of level, so hooking it HEAD is the robust, loader-neutral
 * equivalent the Fabric side already relies on.
 */
@Mixin(Minecraft.class)
public abstract class MinecraftMixin {
    @Inject(method = "tick", at = @At("HEAD"))
    private void trove$onTick(CallbackInfo ci) {
        ClientLifecycle.dispatchTick();
    }
}
