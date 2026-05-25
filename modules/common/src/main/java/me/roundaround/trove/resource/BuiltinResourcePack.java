package me.roundaround.trove.resource;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

// Loader-neutral built-in resource pack registration. Consumer mods call
// register(...) at mod init from any thread; the request is queued in the
// static REGISTRATIONS list and forwarded to whichever per-loader Bridge has
// been bootstrapped. Each per-loader trove-{loader}-core ships a Bridge that
// wires the registration into that loader's pack-discovery hook:
//   - Fabric:   net.fabricmc.fabric.api.resource.v1.ResourceLoader#registerBuiltinPack
//   - NeoForge: AddPackFindersEvent on the mod bus
//   - Forge:    AddPackFindersEvent.BUS
//
// All three load packs from resourcepacks/<packId>/ inside the consumer mod
// JAR (Fabric's convention). The NeoForge / Forge bridges construct the Pack
// object explicitly rather than using NeoForge's addPackFinders helper, which
// reads from resources/<path>/ instead — keeping the JAR layout uniform across
// loaders.
//
// shouldForceVersionCompat is consulted by the loader-neutral
// ResourcePackProfileMixin to extend a pack's supported_formats range to
// include the current MC pack version. Useful when a bundled pack ships a
// pack_format from an older MC release and the consumer wants it selectable
// in the current MC without nagging the user about compat.
public final class BuiltinResourcePack {

    public record Registration(
            Identifier id,
            String modId,
            Component packName,
            PackActivation activation,
            boolean forceVersionCompat
    ) {
        public Registration {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(modId, "modId");
            Objects.requireNonNull(packName, "packName");
            Objects.requireNonNull(activation, "activation");
        }
    }

    // A loader-side adapter that knows how to actually register a built-in
    // pack with the loader's pack-discovery API. Per-loader trove-{loader}-core
    // installs an implementation via bootstrap(...) at init time.
    @FunctionalInterface
    public interface Bridge {
        // Called for each registration. The Bridge may register the pack
        // synchronously (Fabric, whose API accepts late registrations) or
        // defer until its loader's pack-discovery event fires (NeoForge /
        // Forge, where the AddPackFindersEvent window is the only valid
        // registration point).
        void onRegister(Registration registration);
    }

    private static final List<Registration> REGISTRATIONS = new CopyOnWriteArrayList<>();
    private static final Set<String> FORCED_IDS = ConcurrentHashMap.newKeySet();
    private static volatile Bridge bridge;

    private BuiltinResourcePack() {
    }

    // Register a built-in resource pack at activation=NORMAL with
    // forceVersionCompat=true — matches RoundaLib's 3-arg overload default.
    public static void register(String modId, String packId, Component packName) {
        register(modId, packId, packName, PackActivation.NORMAL, true);
    }

    public static void register(
            String modId,
            String packId,
            Component packName,
            PackActivation activation,
            boolean forceVersionCompat) {
        Identifier id = Identifier.fromNamespaceAndPath(modId, packId);
        Registration registration = new Registration(
                id, modId, packName, activation, forceVersionCompat);
        REGISTRATIONS.add(registration);
        if (forceVersionCompat) {
            FORCED_IDS.add(id.toString());
        }
        Bridge current = bridge;
        if (current != null) {
            current.onRegister(registration);
        }
    }

    // Snapshot of every registration seen so far. Per-loader bridges that
    // defer their actual loader-API call (NeoForge / Forge, on
    // AddPackFindersEvent fire) iterate this on event time so registrations
    // that happened BEFORE the bridge was bootstrapped still get picked up.
    public static List<Registration> registrations() {
        return List.copyOf(REGISTRATIONS);
    }

    // Consulted by ResourcePackProfileMixin to decide whether to widen a
    // pack's supported_formats range. PackLocationInfo.id() returns the
    // namespaced id as a String — same format Identifier.toString() emits,
    // which is what we add to FORCED_IDS at registration time.
    public static boolean shouldForceVersionCompat(String id) {
        return FORCED_IDS.contains(id);
    }

    // Called by per-loader trove-{loader}-core at bootstrap time. Replays
    // every registration captured before the bridge was installed, so
    // consumer code that calls register(...) before Trove's bootstrap runs
    // still reaches the loader's API.
    //
    // Idempotent — replaces any previously installed bridge. Multiple
    // consumer mods bundling the same Trove version each call this safely
    // on their own bootstrap path.
    public static void bootstrap(Bridge impl) {
        Objects.requireNonNull(impl, "impl");
        bridge = impl;
        for (Registration registration : REGISTRATIONS) {
            impl.onRegister(registration);
        }
    }
}
