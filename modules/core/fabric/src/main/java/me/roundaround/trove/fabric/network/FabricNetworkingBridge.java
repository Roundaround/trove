package me.roundaround.trove.fabric.network;

import me.roundaround.trove.env.Env;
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

    @Override
    public boolean canSend(ServerPlayer player, CustomPacketPayload.Type<?> type) {
        return ServerPlayNetworking.canSend(player, type);
    }

    @SuppressWarnings("unchecked")
    @Override
    public <T extends CustomPacketPayload> void onRegisterC2S(TroveNetworking.C2SRegistration<T> reg) {
        PayloadTypeRegistry.serverboundPlay().register(
                reg.type(),
                (StreamCodec<? super RegistryFriendlyByteBuf, T>) reg.codec());
        ServerPlayNetworking.registerGlobalReceiver(reg.type(),
                (payload, context) -> context.server().execute(
                        () -> reg.handler().handle(payload, context.player())));
    }

    @SuppressWarnings("unchecked")
    @Override
    public <T extends CustomPacketPayload> void onRegisterS2C(TroveNetworking.S2CRegistration<T> reg) {
        // Type registration runs on both sides: the server encodes/sends the clientbound payload.
        PayloadTypeRegistry.clientboundPlay().register(
                reg.type(),
                (StreamCodec<? super RegistryFriendlyByteBuf, T>) reg.codec());
        // Client-only: ClientPlayNetworking is Fabric @Environment(CLIENT), absent on a dedicated
        // server. registerS2C runs in common consumer init, so the receiver call must be gated —
        // lazy class-loading then never resolves ClientPlayNetworking on the server.
        if (Env.current() == Env.CLIENT) {
            ClientPlayNetworking.registerGlobalReceiver(reg.type(),
                    (payload, context) -> context.client().execute(
                            () -> reg.handler().handle(payload)));
        }
    }
}
