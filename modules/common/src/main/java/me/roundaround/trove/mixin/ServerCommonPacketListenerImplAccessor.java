package me.roundaround.trove.mixin;

import net.minecraft.network.Connection;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Exposes a server listener's {@link Connection}, which the NeoForge and Forge networking bridges need
 * to ask their loader whether the remote negotiated a channel. Both loaders patch in their own getter,
 * but loader modules compile against unpatched Minecraft, so neither is visible here.
 */
@Mixin(ServerCommonPacketListenerImpl.class)
public interface ServerCommonPacketListenerImplAccessor {
    @Accessor("connection")
    Connection trove$getConnection();
}
