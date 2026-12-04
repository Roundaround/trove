package me.roundaround.trove.mixin;

import me.roundaround.trove.util.PathAccessor;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Single-player and dedicated servers both open a world's pack repository before loading its data packs.
@Mixin(ServerPacksSource.class)
public abstract class ServerPacksSourceMixin {
    @Inject(
            method = "createPackRepository(Lnet/minecraft/world/level/storage/LevelStorageSource$LevelStorageAccess;)Lnet/minecraft/server/packs/repository/PackRepository;",
            at = @At("HEAD")
    )
    private static void trove$attachWorldDir(
            LevelStorageSource.LevelStorageAccess session,
            CallbackInfoReturnable<PackRepository> cir
    ) {
        PathAccessor.get().onWorldSessionCreating(session);
    }
}
