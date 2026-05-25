package me.roundaround.trove.mixin;

import me.roundaround.trove.resource.BuiltinResourcePack;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.metadata.pack.PackFormat;
import net.minecraft.server.packs.metadata.pack.PackMetadataSection;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.util.InclusiveRange;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.Comparator;

// Loader-neutral — only references net.minecraft.* + org.spongepowered.asm.mixin.*
// + trove-common's BuiltinResourcePack. Fabric / NeoForge / Forge all use vanilla
// Pack.readPackMetadata, so a single mixin in trove-common covers all three.
//
// When a pack registered via BuiltinResourcePack.register(..., forceVersionCompat=true)
// is being read, this mixin widens the pack's supported_formats InclusiveRange to
// include the current MC pack version. PackCompatibility.forVersion(range, current),
// called immediately after on the redirected range, then returns COMPATIBLE
// instead of TOO_OLD / TOO_NEW. Lets a bundled pack ship a pack_format from an
// older MC release without nagging the user about compat selection.
//
// Implementation: plain SpongePowered Mixin (no mixinextras dep needed on trove-
// common's compile classpath). @Inject at HEAD captures the (info, currentVersion)
// pair into a ThreadLocal so the @Redirect on supportedFormats() can consult
// shouldForceVersionCompat without losing access to the outer method's args.
// @Inject at RETURN clears the ThreadLocal. The thread-local-leak window in the
// exceptional-throw case is fine — the next call's HEAD inject overwrites it.
@Mixin(Pack.class)
public abstract class ResourcePackProfileMixin {

    private record Context(PackLocationInfo info, PackFormat currentVersion) {
    }

    private static final ThreadLocal<Context> trove$activeContext = new ThreadLocal<>();

    @Inject(method = "readPackMetadata", at = @At("HEAD"))
    private static void trove$captureContext(
            PackLocationInfo info,
            Pack.ResourcesSupplier resources,
            PackFormat currentVersion,
            PackType packType,
            CallbackInfoReturnable<Pack.Metadata> cir) {
        trove$activeContext.set(new Context(info, currentVersion));
    }

    @Inject(method = "readPackMetadata", at = @At("RETURN"))
    private static void trove$clearContext(
            PackLocationInfo info,
            Pack.ResourcesSupplier resources,
            PackFormat currentVersion,
            PackType packType,
            CallbackInfoReturnable<Pack.Metadata> cir) {
        trove$activeContext.remove();
    }

    @Redirect(method = "readPackMetadata", at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/server/packs/metadata/pack/PackMetadataSection;supportedFormats()Lnet/minecraft/util/InclusiveRange;"))
    private static InclusiveRange<PackFormat> trove$adjustSupportedFormatsRange(
            PackMetadataSection metadata) {
        InclusiveRange<PackFormat> original = metadata.supportedFormats();
        Context context = trove$activeContext.get();
        if (context == null || !BuiltinResourcePack.shouldForceVersionCompat(context.info().id())) {
            return original;
        }
        // Splice the current version into the range and re-sort. Handles both
        // "current is below the declared range" (range moves down to cover it)
        // and "current is above" (range moves up). PackFormat is Comparable
        // (major then minor).
        ArrayList<PackFormat> bounds = new ArrayList<>(3);
        bounds.add(original.minInclusive());
        bounds.add(original.maxInclusive());
        bounds.add(context.currentVersion());
        bounds.sort(Comparator.naturalOrder());
        return new InclusiveRange<>(bounds.getFirst(), bounds.getLast());
    }
}
