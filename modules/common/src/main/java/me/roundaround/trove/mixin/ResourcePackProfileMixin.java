package me.roundaround.trove.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import me.roundaround.trove.resource.BuiltinResourcePack;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.metadata.pack.PackFormat;
import net.minecraft.server.packs.metadata.pack.PackMetadataSection;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.util.InclusiveRange;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.ArrayList;
import java.util.Comparator;

// Loader-neutral — only references net.minecraft.* + SpongePowered Mixin +
// MixinExtras (@WrapOperation / @Local) + trove-common's BuiltinResourcePack.
// Fabric / NeoForge / Forge all use vanilla Pack.readPackMetadata, so a single
// mixin in trove-common covers all three.
//
// When a pack registered via BuiltinResourcePack.register(..., forceVersionCompat=true)
// is being read, this mixin widens the pack's supported_formats InclusiveRange to
// include the current MC pack version. PackCompatibility.forVersion(range, current),
// called immediately after on the wrapped range, then returns COMPATIBLE instead of
// TOO_OLD / TOO_NEW. Lets a bundled pack ship a pack_format from an older MC release
// without nagging the user about compat selection.
//
// MUST use a *composable* injector (@WrapOperation), NEVER a plain @Redirect.
// Allay bundles Trove into each consumer under a RELOCATED namespace, so when two
// Trove consumers run together TWO copies of this mixin both apply to the same
// vanilla Pack.readPackMetadata. @Redirect is exclusive: a second redirector on
// the same supportedFormats() invoke fails its injection check (defaultRequire=1)
// and crashes the game at pack load. @WrapOperation is stackable by design — each
// relocated copy wraps the operation and chains through original.call(...), so
// consumer A's copy widens A's packs while B's copy passes them through (its
// FORCED_IDS set is keyed to B's own mod ids), and vice versa.
//
// This mirrors RoundaLib's original PackMixin, which used @WrapOperation for
// exactly this reason. A prior rewrite to plain-Mixin @Redirect + a ThreadLocal
// (to avoid the MixinExtras compile dep on trove-common) is what regressed it
// into a hard crash whenever two Trove consumers ran together. Do not "simplify"
// it back.
@Mixin(Pack.class)
public abstract class ResourcePackProfileMixin {

    @WrapOperation(method = "readPackMetadata", at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/server/packs/metadata/pack/PackMetadataSection;supportedFormats()Lnet/minecraft/util/InclusiveRange;"))
    private static InclusiveRange<PackFormat> trove$adjustSupportedFormatsRange(
            PackMetadataSection metadata,
            Operation<InclusiveRange<PackFormat>> original,
            @Local(argsOnly = true) PackLocationInfo info,
            @Local(argsOnly = true) PackFormat currentVersion) {
        InclusiveRange<PackFormat> range = original.call(metadata);
        if (!BuiltinResourcePack.shouldForceVersionCompat(info.id())) {
            return range;
        }
        // Splice the current version into the range and re-sort. Handles both
        // "current is below the declared range" (range moves down to cover it)
        // and "current is above" (range moves up). PackFormat is Comparable
        // (major then minor).
        ArrayList<PackFormat> bounds = new ArrayList<>(3);
        bounds.add(range.minInclusive());
        bounds.add(range.maxInclusive());
        bounds.add(currentVersion);
        bounds.sort(Comparator.naturalOrder());
        return new InclusiveRange<>(bounds.getFirst(), bounds.getLast());
    }
}
