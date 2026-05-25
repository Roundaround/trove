package me.roundaround.trove.forge.network;

import me.roundaround.trove.network.TroveNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.network.CustomPayloadEvent;
import net.minecraftforge.network.Channel;
import net.minecraftforge.network.ChannelBuilder;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.payload.PayloadFlow;

import java.util.function.BiConsumer;

public final class ForgeNetworkingBridge implements TroveNetworking.Bridge {
    @SuppressWarnings("rawtypes")
    private Channel channel;

    @SuppressWarnings("unchecked")
    public void register() {
        var c2s = TroveNetworking.c2sRegistrations();
        var s2c = TroveNetworking.s2cRegistrations();

        PayloadFlow<RegistryFriendlyByteBuf, CustomPacketPayload> flow = ChannelBuilder
                .named(Identifier.fromNamespaceAndPath("trove", "main"))
                .optional()
                .payloadChannel()
                .play()
                .serverbound();

        for (TroveNetworking.C2SRegistration<?> reg : c2s) {
            applyC2S(flow, reg);
        }

        var clientFlow = flow.clientbound();
        for (TroveNetworking.S2CRegistration<?> reg : s2c) {
            applyS2C(clientFlow, reg);
        }

        this.channel = clientFlow.build();
        TroveNetworking.bootstrap(this);
    }

    @Override
    public void sendToServer(CustomPacketPayload payload) {
        channel.send(payload, PacketDistributor.SERVER.noArg());
    }

    @Override
    public void sendToClient(ServerPlayer player, CustomPacketPayload payload) {
        channel.send(payload, PacketDistributor.PLAYER.with(player));
    }

    @SuppressWarnings("unchecked")
    private static <T extends CustomPacketPayload> void applyC2S(
            PayloadFlow<RegistryFriendlyByteBuf, CustomPacketPayload> flow,
            TroveNetworking.C2SRegistration<?> raw) {
        TroveNetworking.C2SRegistration<T> reg = (TroveNetworking.C2SRegistration<T>) raw;
        BiConsumer<T, CustomPayloadEvent.Context> handler = (payload, context) -> {
            context.enqueueWork(() -> reg.handler().handle(payload, context.getSender()));
            context.setPacketHandled(true);
        };
        flow.add(reg.type(), (StreamCodec) reg.codec(), (BiConsumer) handler);
    }

    @SuppressWarnings("unchecked")
    private static <T extends CustomPacketPayload> void applyS2C(
            PayloadFlow<RegistryFriendlyByteBuf, CustomPacketPayload> flow,
            TroveNetworking.S2CRegistration<?> raw) {
        TroveNetworking.S2CRegistration<T> reg = (TroveNetworking.S2CRegistration<T>) raw;
        BiConsumer<T, CustomPayloadEvent.Context> handler = (payload, context) -> {
            context.enqueueWork(() -> reg.handler().handle(payload));
            context.setPacketHandled(true);
        };
        flow.add(reg.type(), (StreamCodec) reg.codec(), (BiConsumer) handler);
    }
}
