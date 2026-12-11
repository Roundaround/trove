package me.roundaround.trove.forge.network;

import me.roundaround.trove.forge.client.ForgeClientPacketProcessor;
import me.roundaround.trove.mixin.ServerCommonPacketListenerImplAccessor;
import me.roundaround.trove.network.TroveNetworking;
import net.minecraft.network.PacketListener;
import net.minecraft.network.PacketProcessor;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.PacketType;
import net.minecraft.network.protocol.common.ClientCommonPacketListener;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.network.CustomPayloadEvent;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.network.Channel;
import net.minecraftforge.network.ChannelBuilder;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.payload.PayloadFlow;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

public final class ForgeNetworkingBridge implements TroveNetworking.Bridge {
    private final List<TroveNetworking.C2SRegistration<?>> pendingC2S = new ArrayList<>();
    private final List<TroveNetworking.S2CRegistration<?>> pendingS2C = new ArrayList<>();
    @SuppressWarnings("rawtypes")
    private volatile Channel channel;
    private volatile String modId;

    public void register(FMLJavaModLoadingContext context) {
        // Namespace the transport channel per consumer: two mods each bundling their own relocated copy
        // of Trove would otherwise both build a "trove:main" channel and collide on that global id.
        this.modId = context.getContainer().getModId();
        TroveNetworking.bootstrap(this);

        FMLCommonSetupEvent.getBus(context.getModBusGroup())
                .addListener(event -> buildChannel());
    }

    @Override
    public void sendToServer(CustomPacketPayload payload) {
        channel.send(payload, PacketDistributor.SERVER.noArg());
    }

    @Override
    public void sendToClient(ServerPlayer player, CustomPacketPayload payload) {
        channel.send(payload, PacketDistributor.PLAYER.with(player));
    }

    @Override
    public boolean canSend(ServerPlayer player, CustomPacketPayload.Type<?> type) {
        // Every payload shares this consumer's one channel, so the remote either has all of them or none.
        Channel<?> ch = channel;
        return ch != null && ch.isRemotePresent(
                ((ServerCommonPacketListenerImplAccessor) player.connection).trove$getConnection());
    }

    @Override
    public <T extends CustomPacketPayload> void onRegisterC2S(TroveNetworking.C2SRegistration<T> registration) {
        pendingC2S.add(registration);
    }

    @Override
    public <T extends CustomPacketPayload> void onRegisterS2C(TroveNetworking.S2CRegistration<T> registration) {
        pendingS2C.add(registration);
    }

    @SuppressWarnings("unchecked")
    private void buildChannel() {
        // Forge's server-list ping reports an optional channel as required, so a mod with no payloads gets none
        if (pendingC2S.isEmpty() && pendingS2C.isEmpty()) {
            return;
        }
        PayloadFlow<RegistryFriendlyByteBuf, CustomPacketPayload> flow = ChannelBuilder
                .named(Identifier.fromNamespaceAndPath(this.modId, "main"))
                .optional()
                .payloadChannel()
                .play()
                .serverbound();

        for (TroveNetworking.C2SRegistration<?> reg : pendingC2S) {
            addC2S(flow, reg);
        }

        var clientFlow = flow.clientbound();
        for (TroveNetworking.S2CRegistration<?> reg : pendingS2C) {
            addS2C(clientFlow, reg);
        }

        this.channel = clientFlow.build();
    }

    @SuppressWarnings("unchecked")
    private static <T extends CustomPacketPayload> void addC2S(
            PayloadFlow<RegistryFriendlyByteBuf, CustomPacketPayload> flow,
            TroveNetworking.C2SRegistration<?> raw) {
        TroveNetworking.C2SRegistration<T> reg = (TroveNetworking.C2SRegistration<T>) raw;
        BiConsumer<T, CustomPayloadEvent.Context> handler = (payload, context) -> {
            ServerPlayer sender = context.getSender();
            runInOrder(
                    sender.level().getServer().packetProcessor(),
                    sender.connection,
                    PacketFlow.SERVERBOUND,
                    reg.type().id(),
                    () -> reg.handler().handle(payload, sender));
            context.setPacketHandled(true);
        };
        flow.add(reg.type(), (StreamCodec) reg.codec(), (BiConsumer) handler);
    }

    @SuppressWarnings("unchecked")
    private static <T extends CustomPacketPayload> void addS2C(
            PayloadFlow<RegistryFriendlyByteBuf, CustomPacketPayload> flow,
            TroveNetworking.S2CRegistration<?> raw) {
        TroveNetworking.S2CRegistration<T> reg = (TroveNetworking.S2CRegistration<T>) raw;
        BiConsumer<T, CustomPayloadEvent.Context> handler = (payload, context) -> {
            runInOrder(
                    ForgeClientPacketProcessor.get(),
                    (ClientCommonPacketListener) context.getConnection().getPacketListener(),
                    PacketFlow.CLIENTBOUND,
                    reg.type().id(),
                    () -> reg.handler().handle(payload));
            context.setPacketHandled(true);
        };
        flow.add(reg.type(), (StreamCodec) reg.codec(), (BiConsumer) handler);
    }

    // Forge dispatches payloads on the network thread; queue them with vanilla packets so they keep their order
    private static <L extends PacketListener & PacketProcessor.Handler> void runInOrder(
            PacketProcessor processor,
            L listener,
            PacketFlow flow,
            Identifier id,
            Runnable handler) {
        if (processor.isSameThread()) {
            handler.run();
        } else {
            processor.scheduleIfPossible(listener, new QueuedPayload<>(new PacketType<>(flow, id), handler));
        }
    }

    private record QueuedPayload<L extends PacketListener>(PacketType<QueuedPayload<L>> type, Runnable handler)
            implements Packet<L> {
        @Override
        public void handle(L listener) {
            this.handler.run();
        }
    }
}
