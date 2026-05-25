package me.roundaround.trove.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

public final class TroveNetworking {

    @FunctionalInterface
    public interface ServerPayloadHandler<T extends CustomPacketPayload> {
        void handle(T payload, ServerPlayer player);
    }

    @FunctionalInterface
    public interface ClientPayloadHandler<T extends CustomPacketPayload> {
        void handle(T payload);
    }

    public record C2SRegistration<T extends CustomPacketPayload>(
            CustomPacketPayload.Type<T> type,
            StreamCodec<? super RegistryFriendlyByteBuf, T> codec,
            ServerPayloadHandler<T> handler
    ) {
        public C2SRegistration {
            Objects.requireNonNull(type, "type");
            Objects.requireNonNull(codec, "codec");
            Objects.requireNonNull(handler, "handler");
        }
    }

    public record S2CRegistration<T extends CustomPacketPayload>(
            CustomPacketPayload.Type<T> type,
            StreamCodec<? super RegistryFriendlyByteBuf, T> codec,
            ClientPayloadHandler<T> handler
    ) {
        public S2CRegistration {
            Objects.requireNonNull(type, "type");
            Objects.requireNonNull(codec, "codec");
            Objects.requireNonNull(handler, "handler");
        }
    }

    public interface Bridge {
        void sendToServer(CustomPacketPayload payload);

        void sendToClient(ServerPlayer player, CustomPacketPayload payload);
    }

    private static final List<C2SRegistration<?>> C2S_REGISTRATIONS = new CopyOnWriteArrayList<>();
    private static final List<S2CRegistration<?>> S2C_REGISTRATIONS = new CopyOnWriteArrayList<>();
    private static volatile Bridge bridge;

    private TroveNetworking() {
    }

    public static <T extends CustomPacketPayload> void registerC2S(
            CustomPacketPayload.Type<T> type,
            StreamCodec<? super RegistryFriendlyByteBuf, T> codec,
            ServerPayloadHandler<T> handler) {
        C2S_REGISTRATIONS.add(new C2SRegistration<>(type, codec, handler));
    }

    public static <T extends CustomPacketPayload> void registerS2C(
            CustomPacketPayload.Type<T> type,
            StreamCodec<? super RegistryFriendlyByteBuf, T> codec,
            ClientPayloadHandler<T> handler) {
        S2C_REGISTRATIONS.add(new S2CRegistration<>(type, codec, handler));
    }

    public static void sendToServer(CustomPacketPayload payload) {
        Bridge b = bridge;
        if (b == null) {
            throw new IllegalStateException(
                    "TroveNetworking.sendToServer() called before bootstrap(). "
                            + "The loader-side core module is responsible for bootstrap.");
        }
        b.sendToServer(payload);
    }

    public static void sendToClient(ServerPlayer player, CustomPacketPayload payload) {
        Bridge b = bridge;
        if (b == null) {
            throw new IllegalStateException(
                    "TroveNetworking.sendToClient() called before bootstrap(). "
                            + "The loader-side core module is responsible for bootstrap.");
        }
        b.sendToClient(player, payload);
    }

    public static List<C2SRegistration<?>> c2sRegistrations() {
        return List.copyOf(C2S_REGISTRATIONS);
    }

    public static List<S2CRegistration<?>> s2cRegistrations() {
        return List.copyOf(S2C_REGISTRATIONS);
    }

    public static void bootstrap(Bridge impl) {
        Objects.requireNonNull(impl, "impl");
        bridge = impl;
    }
}
