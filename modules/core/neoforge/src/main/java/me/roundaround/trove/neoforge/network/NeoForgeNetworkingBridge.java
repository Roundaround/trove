package me.roundaround.trove.neoforge.network;

import me.roundaround.trove.network.TroveNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadHandler;

public final class NeoForgeNetworkingBridge implements TroveNetworking.Bridge {
    public void register(IEventBus modBus) {
        modBus.addListener(RegisterPayloadHandlersEvent.class, this::onRegisterPayloads);
        TroveNetworking.bootstrap(this);
    }

    @Override
    public void sendToServer(CustomPacketPayload payload) {
        ClientPacketDistributor.sendToServer(payload);
    }

    @Override
    public void sendToClient(ServerPlayer player, CustomPacketPayload payload) {
        PacketDistributor.sendToPlayer(player, payload);
    }

    private void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        for (TroveNetworking.C2SRegistration<?> reg : TroveNetworking.c2sRegistrations()) {
            applyC2S(event, reg);
        }
        for (TroveNetworking.S2CRegistration<?> reg : TroveNetworking.s2cRegistrations()) {
            applyS2C(event, reg);
        }
    }

    @SuppressWarnings("unchecked")
    private static <T extends CustomPacketPayload> void applyC2S(
            RegisterPayloadHandlersEvent event,
            TroveNetworking.C2SRegistration<?> raw) {
        TroveNetworking.C2SRegistration<T> reg = (TroveNetworking.C2SRegistration<T>) raw;
        IPayloadHandler<T> handler = (payload, context) ->
                context.enqueueWork(() -> reg.handler().handle(payload, (ServerPlayer) context.player()));
        event.registrar("trove").playToServer(
                reg.type(),
                (StreamCodec<? super RegistryFriendlyByteBuf, T>) reg.codec(),
                handler);
    }

    @SuppressWarnings("unchecked")
    private static <T extends CustomPacketPayload> void applyS2C(
            RegisterPayloadHandlersEvent event,
            TroveNetworking.S2CRegistration<?> raw) {
        TroveNetworking.S2CRegistration<T> reg = (TroveNetworking.S2CRegistration<T>) raw;
        IPayloadHandler<T> handler = (payload, context) ->
                context.enqueueWork(() -> reg.handler().handle(payload));
        event.registrar("trove").playToClient(
                reg.type(),
                (StreamCodec<? super RegistryFriendlyByteBuf, T>) reg.codec(),
                handler);
    }
}
