package me.roundaround.trove.gametest;

import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ServerboundRenameItemPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * A driver for the container menu currently open on the client — returned by
 * {@link ClientWorld#openMenu}. Every method runs on the render thread and drives
 * the real {@code MultiPlayerGameMode} container-click path (the same packets a
 * human's mouse sends), so the server-side menu logic — anvil cost / rename,
 * enchanting, bundle transfer — runs exactly as it does in play.
 *
 * <p>Slot indices are menu-relative: the container's own slots come first (e.g.
 * {@code AnvilMenu.INPUT_SLOT=0, ADDITIONAL_SLOT=1, RESULT_SLOT=2}), then the
 * player inventory. Use {@link #findSlot} to locate an item without hard-coding
 * indices. The menu is read live off {@code player.containerMenu} on each call, so
 * a handle stays valid for the lifetime of the open screen.
 */
public final class ClientMenu {
    private final ClientTestContext context;

    ClientMenu(ClientTestContext context) {
        this.context = context;
    }

    private static AbstractContainerMenu menu(Minecraft mc) {
        return ClientWorld.requirePlayer(mc).containerMenu;
    }

    /** Index of the first slot holding {@code itemId} (e.g. {@code "minecraft:diamond_sword"}), or -1 if none. */
    public int findSlot(String itemId) {
        Item target = BuiltInRegistries.ITEM.get(Identifier.parse(itemId))
                .orElseThrow(() -> new GameTestAssertionException("unknown item: " + itemId))
                .value();
        return findSlot(stack -> stack.getItem() == target);
    }

    /** Index of the first slot holding {@code item}, or -1 if none. */
    public int findSlot(Item item) {
        return findSlot(stack -> stack.getItem() == item);
    }

    /** Index of the first slot whose stack matches {@code predicate}, or -1 if none. */
    public int findSlot(Predicate<ItemStack> predicate) {
        return context.computeOnClient(mc -> {
            AbstractContainerMenu menu = menu(mc);
            for (int i = 0; i < menu.slots.size(); i++) {
                ItemStack stack = menu.slots.get(i).getItem();
                if (!stack.isEmpty() && predicate.test(stack)) {
                    return i;
                }
            }
            return -1;
        });
    }

    /** The stack in menu slot {@code index} (a live read; {@link ItemStack#EMPTY} if the slot is empty). */
    public ItemStack stack(int index) {
        return context.computeOnClient(mc -> {
            AbstractContainerMenu menu = menu(mc);
            if (index < 0 || index >= menu.slots.size()) {
                throw new GameTestAssertionException("stack(" + index + "): menu has " + menu.slots.size() + " slots");
            }
            return menu.slots.get(index).getItem();
        });
    }

    /** The number of slots in the open menu (container slots first, then the player inventory). */
    public int slotCount() {
        return context.computeOnClient(mc -> menu(mc).slots.size());
    }

    /** A copy of every slot's stack, in menu-slot order — a snapshot to diff or assert over. */
    public List<ItemStack> snapshot() {
        return context.computeOnClient(mc -> {
            AbstractContainerMenu menu = menu(mc);
            List<ItemStack> out = new ArrayList<>(menu.slots.size());
            for (Slot slot : menu.slots) {
                out.add(slot.getItem().copy());
            }
            return out;
        });
    }

    /** Indices of every slot whose stack matches {@code predicate} ({@link #findSlot} returns only the first). */
    public List<Integer> findSlots(Predicate<ItemStack> predicate) {
        return context.computeOnClient(mc -> {
            AbstractContainerMenu menu = menu(mc);
            List<Integer> out = new ArrayList<>();
            for (int i = 0; i < menu.slots.size(); i++) {
                ItemStack stack = menu.slots.get(i).getItem();
                if (!stack.isEmpty() && predicate.test(stack)) {
                    out.add(i);
                }
            }
            return out;
        });
    }

    /** Total count of {@code item} across every slot in the open menu. */
    public int count(Item item) {
        return count(stack -> stack.getItem() == item);
    }

    /** Total count across every slot whose stack matches {@code predicate}. */
    public int count(Predicate<ItemStack> predicate) {
        return context.computeOnClient(mc -> {
            int total = 0;
            for (Slot slot : menu(mc).slots) {
                ItemStack stack = slot.getItem();
                if (!stack.isEmpty() && predicate.test(stack)) {
                    total += stack.getCount();
                }
            }
            return total;
        });
    }

    /** Left-click slot {@code index} — pick up its stack, or place the carried stack into it. */
    public void pickup(int index) {
        click(index, 0, ContainerInput.PICKUP);
    }

    /**
     * Right-click slot {@code index} (button 1) — split / single-item place. This is
     * the click that drives the bundle PRIMARY path (a carried bundle right-clicked
     * onto a stack, or a carried stack right-clicked onto a bundle).
     */
    public void rightClick(int index) {
        click(index, 1, ContainerInput.PICKUP);
    }

    /** Shift-click (quick-move) slot {@code index} — e.g. pull an anvil/enchant result into the inventory. */
    public void quickMove(int index) {
        click(index, 0, ContainerInput.QUICK_MOVE);
    }

    /** Alias for {@link #quickMove} — reads as "take the result out of slot {@code index}". */
    public void take(int index) {
        quickMove(index);
    }

    private void click(int index, int button, ContainerInput input) {
        context.runOnClient(mc -> {
            Player player = ClientWorld.requirePlayer(mc);
            mc.gameMode.handleContainerInput(menu(mc).containerId, index, button, input, player);
        });
        context.waitTick();
    }

    /** Press menu button {@code buttonId} (e.g. an EnchantmentMenu option, 0–2). */
    public void clickMenuButton(int buttonId) {
        context.runOnClient(mc -> mc.gameMode.handleInventoryButtonClick(menu(mc).containerId, buttonId));
        context.waitTicks(2);
    }

    /**
     * Rename the anvil input by sending the vanilla rename packet — exactly what the
     * anvil screen's name field does — so the server recomputes the result slot. Waits
     * a couple ticks afterward for the result to populate.
     */
    public void rename(String newName) {
        context.runOnClient(mc ->
                ClientWorld.requirePlayer(mc).connection.send(new ServerboundRenameItemPacket(newName)));
        context.waitTicks(2);
    }
}
