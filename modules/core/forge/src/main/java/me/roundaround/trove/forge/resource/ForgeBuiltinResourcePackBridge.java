package me.roundaround.trove.forge.resource;

import me.roundaround.trove.Trove;
import me.roundaround.trove.resource.BuiltinResourcePack;
import me.roundaround.trove.resource.PackActivation;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackSelectionConfig;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.KnownPack;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraftforge.event.AddPackFindersEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.forgespi.language.IModFileInfo;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

// Forge-side adapter for BuiltinResourcePack. Same shape as the NeoForge
// bridge: queues registrations via no-op onRegister and replays the snapshot
// on AddPackFindersEvent fire. Forge's AddPackFindersEvent.BUS is the
// subscription point (record event with its own EventBus, not the mod
// BusGroup).
//
// Forge's IModFile.findResource(String...) returns a Path even for paths
// that don't exist in the JAR — the bridge checks Files.isDirectory before
// constructing PackResources so a registration for a missing pack folder
// is logged-and-skipped rather than producing a broken Pack object.
public final class ForgeBuiltinResourcePackBridge implements BuiltinResourcePack.Bridge {

    public void register() {
        AddPackFindersEvent.BUS.addListener(this::onAddPackFinders);
        BuiltinResourcePack.bootstrap(this);
    }

    @Override
    public void onRegister(BuiltinResourcePack.Registration registration) {
        // No-op — see NeoForge bridge javadoc. Replay is centralized.
    }

    private void onAddPackFinders(AddPackFindersEvent event) {
        for (BuiltinResourcePack.Registration registration : BuiltinResourcePack.registrations()) {
            registerOne(event, registration);
        }
    }

    private void registerOne(AddPackFindersEvent event, BuiltinResourcePack.Registration registration) {
        IModFileInfo modFileInfo = ModList.getModFileById(registration.modId());
        if (modFileInfo == null) {
            Trove.LOGGER.warn(
                    "BuiltinResourcePack: Forge mod container '{}' not found when registering pack '{}'; skipping.",
                    registration.modId(),
                    registration.id());
            return;
        }
        String version = modFileInfo.getMods().getFirst().getVersion().toString();
        Path packRoot = modFileInfo.getFile().findResource("resourcepacks", registration.id().getPath());
        if (!Files.isDirectory(packRoot)) {
            Trove.LOGGER.warn(
                    "BuiltinResourcePack: pack directory 'resourcepacks/{}/' not found in mod '{}'; skipping.",
                    registration.id().getPath(),
                    registration.modId());
            return;
        }

        PackLocationInfo locationInfo = new PackLocationInfo(
                "mod/" + registration.id(),
                registration.packName(),
                packSource(registration.activation()),
                Optional.of(new KnownPack("forge", "mod/" + registration.id(), version)));

        Pack.ResourcesSupplier resources = new PathPackResources.PathResourcesSupplier(packRoot);

        PackSelectionConfig selectionConfig = new PackSelectionConfig(
                registration.activation() == PackActivation.ALWAYS_ENABLED,
                Pack.Position.TOP,
                registration.activation() == PackActivation.DEFAULT_ENABLED);

        Pack pack = Pack.readMetaAndCreate(locationInfo, resources, event.getPackType(), selectionConfig);
        if (pack == null) {
            Trove.LOGGER.warn(
                    "BuiltinResourcePack: pack metadata for '{}' at 'resourcepacks/{}/' is missing or invalid; skipping.",
                    registration.id(),
                    registration.id().getPath());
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
