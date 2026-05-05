package me.roundaround.trove.fabric.mixin;

import me.roundaround.trove.event.ClientLifecycle;
import me.roundaround.trove.fabric.TroveFabricEntrypoint;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerPacksSource.class)
public abstract class ServerPacksSourceMixin {
    @Inject(
            method = "createPackRepository(Lnet/minecraft/world/level/storage/LevelStorageSource$LevelStorageAccess;)Lnet/minecraft/server/packs/repository/PackRepository;",
            at = @At("HEAD")
    )
    private static void trove$beforeCreate(
            LevelStorageSource.LevelStorageAccess session,
            CallbackInfoReturnable<PackRepository> cir
    ) {
        TroveFabricEntrypoint.pathAccessor().onWorldSessionCreating(session);
        ClientLifecycle.dispatchResourceReload(ClientLifecycle.Phase.BEFORE);
    }

    @Inject(
            method = "createPackRepository(Lnet/minecraft/world/level/storage/LevelStorageSource$LevelStorageAccess;)Lnet/minecraft/server/packs/repository/PackRepository;",
            at = @At("RETURN")
    )
    private static void trove$afterCreate(
            LevelStorageSource.LevelStorageAccess session,
            CallbackInfoReturnable<PackRepository> cir
    ) {
        ClientLifecycle.dispatchResourceReload(ClientLifecycle.Phase.AFTER);
    }
}
