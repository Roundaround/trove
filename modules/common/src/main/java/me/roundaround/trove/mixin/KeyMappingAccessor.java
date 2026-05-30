package me.roundaround.trove.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Exposes {@link KeyMapping}'s currently-bound key so client code can poll its physical held state
 * via {@link InputConstants#isKeyDown}. Vanilla offers no public getter for the bound key (only
 * {@link KeyMapping#getDefaultKey()}, which ignores user rebinds), and {@link KeyMapping#isDown()} is
 * only kept current while no {@code Screen} is open — so "is this keybind held right now, even inside
 * a container screen" needs the raw key plus a GLFW poll. Client-only; see {@code trove-common.mixins.json}.
 */
@Mixin(KeyMapping.class)
public interface KeyMappingAccessor {
    @Accessor("key")
    InputConstants.Key trove$getKey();
}
