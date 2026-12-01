package me.roundaround.trove.mixin;

import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;

/**
 * Exposes the messages the chat HUD has received (newest first). Vanilla keeps them private and only
 * offers the player's own sent history, so a client game test that needs to read command feedback
 * has no other way at it. Client-only; see {@code trove-common.mixins.json}.
 */
@Mixin(ChatComponent.class)
public interface ChatComponentAccessor {
    @Accessor("allMessages")
    List<GuiMessage> trove$getAllMessages();
}
