package me.roundaround.trove.mixin;

import me.roundaround.trove.event.ScreenTooltips;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.List;

/** Feeds {@link ScreenTooltips}: every public tooltip overload funnels into this private method. Client-only. */
@Mixin(GuiGraphicsExtractor.class)
public abstract class GuiGraphicsExtractorMixin {
    @Inject(
            method = "setTooltipForNextFrameInternal(Lnet/minecraft/client/gui/Font;Ljava/util/List;IILnet/minecraft/client/gui/screens/inventory/tooltip/ClientTooltipPositioner;Lnet/minecraft/resources/Identifier;ZZ)V",
            at = @At("HEAD"))
    private void trove$dispatchTooltip(
            Font font,
            List<ClientTooltipComponent> lines,
            int x,
            int y,
            ClientTooltipPositioner positioner,
            Identifier style,
            boolean replaceExisting,
            boolean extraSpaceAfterFirstLine,
            CallbackInfo ci) {
        if (!ScreenTooltips.hasListeners() || lines.isEmpty()) {
            return;
        }
        List<FormattedCharSequence> text = new ArrayList<>(lines.size());
        for (ClientTooltipComponent line : lines) {
            if (line instanceof ClientTextTooltipAccessor textLine) {
                text.add(textLine.trove$getText());
            }
        }
        ScreenTooltips.dispatchQueued(text, x, y);
    }
}
