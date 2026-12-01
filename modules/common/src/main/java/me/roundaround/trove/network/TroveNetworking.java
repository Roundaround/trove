package me.roundaround.trove.network;

import me.roundaround.trove.event.Subscription;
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

        boolean canSend(ServerPlayer player, CustomPacketPayload.Type<?> type);

        default <T extends CustomPacketPayload> void onRegisterC2S(C2SRegistration<T> registration) {
        }

        default <T extends CustomPacketPayload> void onRegisterS2C(S2CRegistration<T> registration) {
        }
    }

    /**
     * Observes every payload this mod sends or receives through Trove networking — the hook for tools
     * that watch a mod's own traffic. Runs on the sending or handling thread; keep it cheap.
     */
    @FunctionalInterface
    public interface PayloadTap {
        void onPayload(PayloadDirection direction, CustomPacketPayload payload);
    }

    public enum PayloadDirection {
        C2S_SENT, C2S_RECEIVED, S2C_SENT, S2C_RECEIVED
    }

    private static final List<PayloadTap> TAPS = new CopyOnWriteArrayList<>();
    private static final List<C2SRegistration<?>> C2S_REGISTRATIONS = new CopyOnWriteArrayList<>();
    private static final List<S2CRegistration<?>> S2C_REGISTRATIONS = new CopyOnWriteArrayList<>();
    private static volatile Bridge bridge;

    private TroveNetworking() {
    }

    public static <T extends CustomPacketPayload> void registerC2S(
            CustomPacketPayload.Type<T> type,
            StreamCodec<? super RegistryFriendlyByteBuf, T> codec,
            ServerPayloadHandler<T> handler) {
        C2SRegistration<T> reg = new C2SRegistration<>(type, codec, (payload, player) -> {
            dispatchTap(PayloadDirection.C2S_RECEIVED, payload);
            handler.handle(payload, player);
        });
        C2S_REGISTRATIONS.add(reg);
        Bridge b = bridge;
        if (b != null) {
            b.onRegisterC2S(reg);
        }
    }

    public static <T extends CustomPacketPayload> void registerS2C(
            CustomPacketPayload.Type<T> type,
            StreamCodec<? super RegistryFriendlyByteBuf, T> codec,
            ClientPayloadHandler<T> handler) {
        S2CRegistration<T> reg = new S2CRegistration<>(type, codec, payload -> {
            dispatchTap(PayloadDirection.S2C_RECEIVED, payload);
            handler.handle(payload);
        });
        S2C_REGISTRATIONS.add(reg);
        Bridge b = bridge;
        if (b != null) {
            b.onRegisterS2C(reg);
        }
    }

    public static void sendToServer(CustomPacketPayload payload) {
        Bridge b = bridge;
        if (b == null) {
            throw new IllegalStateException(
                    "TroveNetworking.sendToServer() called before bootstrap(). "
                            + "The loader-side core module is responsible for bootstrap.");
        }
        dispatchTap(PayloadDirection.C2S_SENT, payload);
        b.sendToServer(payload);
    }

    public static void sendToClient(ServerPlayer player, CustomPacketPayload payload) {
        Bridge b = bridge;
        if (b == null) {
            throw new IllegalStateException(
                    "TroveNetworking.sendToClient() called before bootstrap(). "
                            + "The loader-side core module is responsible for bootstrap.");
        }
        dispatchTap(PayloadDirection.S2C_SENT, payload);
        b.sendToClient(player, payload);
    }

    /** Watch every payload this mod sends or receives; see {@link PayloadTap}. */
    public static Subscription tap(PayloadTap tap) {
        TAPS.add(tap);
        return () -> TAPS.remove(tap);
    }

    private static void dispatchTap(PayloadDirection direction, CustomPacketPayload payload) {
        if (TAPS.isEmpty()) {
            return;
        }
        for (PayloadTap tap : TAPS) {
            try {
                tap.onPayload(direction, payload);
            } catch (RuntimeException e) {
                System.err.println("[trove] payload tap failed: " + e);
            }
        }
    }

    public static boolean canSend(ServerPlayer player, CustomPacketPayload.Type<?> type) {
        Bridge b = bridge;
        if (b == null) {
            throw new IllegalStateException(
                    "TroveNetworking.canSend() called before bootstrap(). "
                            + "The loader-side core module is responsible for bootstrap.");
        }
        return b.canSend(player, type);
    }

    public static List<C2SRegistration<?>> c2sRegistrations() {
        return List.copyOf(C2S_REGISTRATIONS);
    }

    public static List<S2CRegistration<?>> s2cRegistrations() {
        return List.copyOf(S2C_REGISTRATIONS);
    }

    @SuppressWarnings("unchecked")
    public static void bootstrap(Bridge impl) {
        Objects.requireNonNull(impl, "impl");
        bridge = impl;
        for (C2SRegistration<?> reg : C2S_REGISTRATIONS) {
            impl.onRegisterC2S((C2SRegistration<CustomPacketPayload>) reg);
        }
        for (S2CRegistration<?> reg : S2C_REGISTRATIONS) {
            impl.onRegisterS2C((S2CRegistration<CustomPacketPayload>) reg);
        }
    }
}
