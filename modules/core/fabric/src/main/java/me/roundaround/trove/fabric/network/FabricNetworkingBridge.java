package me.roundaround.trove.fabric.network;

import me.roundaround.trove.network.TroveNetworking;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

public final class FabricNetworkingBridge implements TroveNetworking.Bridge {
    public void register() {
        for (TroveNetworking.C2SRegistration<?> reg : TroveNetworking.c2sRegistrations()) {
            applyC2S(reg);
        }
        for (TroveNetworking.S2CRegistration<?> reg : TroveNetworking.s2cRegistrations()) {
            applyS2C(reg);
        }
        TroveNetworking.bootstrap(this);
    }

    @Override
    public void sendToServer(CustomPacketPayload payload) {
        ClientPlayNetworking.send(payload);
    }

    @Override
    public void sendToClient(ServerPlayer player, CustomPacketPayload payload) {
        ServerPlayNetworking.send(player, payload);
    }

    @SuppressWarnings("unchecked")
    private static <T extends CustomPacketPayload> void applyC2S(TroveNetworking.C2SRegistration<?> raw) {
        TroveNetworking.C2SRegistration<T> reg = (TroveNetworking.C2SRegistration<T>) raw;
        PayloadTypeRegistry.serverboundPlay().register(
                reg.type(),
                (StreamCodec<? super RegistryFriendlyByteBuf, T>) reg.codec());
        ServerPlayNetworking.registerGlobalReceiver(reg.type(),
                (payload, context) -> context.server().execute(
                        () -> reg.handler().handle(payload, context.player())));
    }

    @SuppressWarnings("unchecked")
    private static <T extends CustomPacketPayload> void applyS2C(TroveNetworking.S2CRegistration<?> raw) {
        TroveNetworking.S2CRegistration<T> reg = (TroveNetworking.S2CRegistration<T>) raw;
        PayloadTypeRegistry.clientboundPlay().register(
                reg.type(),
                (StreamCodec<? super RegistryFriendlyByteBuf, T>) reg.codec());
        ClientPlayNetworking.registerGlobalReceiver(reg.type(),
                (payload, context) -> context.client().execute(
                        () -> reg.handler().handle(payload)));
    }
}
