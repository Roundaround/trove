package me.roundaround.trove.forge.client;

import net.minecraft.client.Minecraft;
import net.minecraft.network.PacketProcessor;

// Client-only: kept out of ForgeNetworkingBridge so a dedicated server never resolves Minecraft.
public final class ForgeClientPacketProcessor {
    private ForgeClientPacketProcessor() {
    }

    public static PacketProcessor get() {
        return Minecraft.getInstance().packetProcessor();
    }
}
