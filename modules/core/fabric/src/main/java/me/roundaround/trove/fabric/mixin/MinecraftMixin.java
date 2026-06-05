package me.roundaround.trove.fabric.mixin;

import me.roundaround.trove.event.ClientLifecycle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.main.GameConfig;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public abstract class MinecraftMixin {
    @Inject(method = "<init>", at = @At("TAIL"))
    private void trove$afterInit(GameConfig args, CallbackInfo ci) {
        ClientLifecycle.dispatchStart();
    }

    // Hook the top-level client tick, NOT handleKeybinds: handleKeybinds only
    // runs while a level is loaded, so dispatching from it starves onTick at the
    // title screen (between/after tests) — every tick-based wait then blocks to
    // its deadline. Minecraft#tick runs every client tick regardless of level,
    // matching the NeoForge/Forge ClientTickEvent.Post bridges.
    @Inject(method = "tick", at = @At("HEAD"))
    private void trove$onTick(CallbackInfo ci) {
        ClientLifecycle.dispatchTick();
    }

    @Inject(method = "close", at = @At("HEAD"))
    private void trove$onStop(CallbackInfo ci) {
        ClientLifecycle.dispatchStop();
    }
}
