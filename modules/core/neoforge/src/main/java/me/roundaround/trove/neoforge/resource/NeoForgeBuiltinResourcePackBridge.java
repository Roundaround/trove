package me.roundaround.trove.neoforge.resource;

import me.roundaround.trove.Trove;
import me.roundaround.trove.resource.BuiltinResourcePack;
import me.roundaround.trove.resource.PackActivation;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackSelectionConfig;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.KnownPack;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.event.AddPackFindersEvent;
import net.neoforged.neoforge.resource.JarContentsPackResources;
import net.neoforged.neoforgespi.language.IModFileInfo;
import net.neoforged.neoforgespi.language.IModInfo;

import java.util.Optional;

// NeoForge-side adapter for BuiltinResourcePack. Unlike Fabric's eager
// ResourceLoader.registerBuiltinPack, NeoForge's pack registration only
// happens inside the AddPackFindersEvent window — the bridge therefore
// queues each onRegister(...) callback and replays it from the event
// listener. Subscribed to the mod bus during TroveNeoForge.bootstrap.
//
// Pack layout convention: resources live at resourcepacks/<packId>/ inside
// the consumer mod JAR (the Fabric convention). Trove's bridge passes that
// prefix to JarContentsPackResources directly, sidestepping NeoForge's
// AddPackFindersEvent#addPackFinders helper — that helper assumes
// prefix == packId (resources at <packId>/ at the jar root) which would
// fork the JAR layout per loader.
public final class NeoForgeBuiltinResourcePackBridge implements BuiltinResourcePack.Bridge {

    public void register(IEventBus modBus) {
        modBus.addListener(AddPackFindersEvent.class, this::onAddPackFinders);
        BuiltinResourcePack.bootstrap(this);
    }

    @Override
    public void onRegister(BuiltinResourcePack.Registration registration) {
        // No-op — registrations sit in BuiltinResourcePack.registrations() until
        // the event fires. Replay is centralized in onAddPackFinders so the
        // pack-type filter (client vs server) is applied uniformly.
    }

    private void onAddPackFinders(AddPackFindersEvent event) {
        for (BuiltinResourcePack.Registration registration : BuiltinResourcePack.registrations()) {
            registerOne(event, registration);
        }
    }

    private void registerOne(AddPackFindersEvent event, BuiltinResourcePack.Registration registration) {
        Optional<IModFileInfo> modFileInfo = ModList.get().getModContainerById(registration.modId())
                .map(c -> c.getModInfo().getOwningFile());
        if (modFileInfo.isEmpty()) {
            Trove.LOGGER.warn(
                    "BuiltinResourcePack: NeoForge mod container '{}' not found when registering pack '{}'; skipping.",
                    registration.modId(),
                    registration.id());
            return;
        }
        IModInfo modInfo = modFileInfo.get().getMods().getFirst();
        String version = modInfo.getVersion().toString();
        String packPath = "resourcepacks/" + registration.id().getPath();

        PackLocationInfo locationInfo = new PackLocationInfo(
                "mod/" + registration.id(),
                registration.packName(),
                packSource(registration.activation()),
                Optional.of(new KnownPack("neoforge", "mod/" + registration.id(), version)));

        Pack.ResourcesSupplier resources = new JarContentsPackResources.JarContentsResourcesSupplier(
                modFileInfo.get().getFile().getContents(), packPath);

        PackSelectionConfig selectionConfig = new PackSelectionConfig(
                registration.activation() == PackActivation.ALWAYS_ENABLED,
                Pack.Position.TOP,
                registration.activation() == PackActivation.DEFAULT_ENABLED);

        Pack pack = Pack.readMetaAndCreate(locationInfo, resources, event.getPackType(), selectionConfig);
        if (pack == null) {
            // readMetaAndCreate returns null if metadata is missing/invalid.
            // The consumer needs to ship a pack.mcmeta at packPath; warn so the
            // failure isn't silent.
            Trove.LOGGER.warn(
                    "BuiltinResourcePack: pack metadata for '{}' at '{}/' is missing or invalid; skipping.",
                    registration.id(),
                    packPath);
            return;
        }
        event.addRepositorySource(packConsumer -> packConsumer.accept(pack));
    }

    // Vanilla auto-adds a source's packs to every NEW world's selection when
    // addAutomatically is set (MinecraftServer.configurePackRepository). Only
    // non-NORMAL activations want that; PackSource.DEFAULT would force NORMAL
    // packs into every fresh world.
    private static PackSource packSource(PackActivation activation) {
        return PackSource.create(
                (name) -> Component.translatable("pack.nameAndSource", name,
                        Component.translatable("pack.source.builtin")),
                activation != PackActivation.NORMAL);
    }
}
