package me.roundaround.trove.mixin;

import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Exposes where a container screen draws its menu and which slot is under the cursor, so slot
 * coordinates can be turned into screen coordinates and back. Client-only.
 */
@Mixin(AbstractContainerScreen.class)
public interface AbstractContainerScreenAccessor {
    @Accessor("leftPos")
    int trove$getLeftPos();

    @Accessor("topPos")
    int trove$getTopPos();

    @Invoker("getHoveredSlot")
    SlotWidget trove$getHoveredSlot();
}
