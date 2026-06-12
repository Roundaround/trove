package me.roundaround.trove.gametest;

import net.minecraft.core.Holder;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;

/**
 * Pure builders for the component-laden stacks durability / enchant tests seed.
 * No client or server state — just constructs an {@link ItemStack} — so it pairs
 * with {@link ClientWorld#setEquipment} / {@link ClientWorld#setInventoryItem},
 * which copy the stack onto the authoritative server player.
 */
public final class ItemStacks {
    private ItemStacks() {
    }

    /** A single {@code item} with its {@code minecraft:damage} component set to {@code damage}. */
    public static ItemStack withDamage(Item item, int damage) {
        ItemStack stack = new ItemStack(item);
        stack.setDamageValue(damage);
        return stack;
    }

    /** A single {@code item} damaged so the next hit breaks it ({@code maxDamage - 1}). */
    public static ItemStack aboutToBreak(Item item) {
        ItemStack stack = new ItemStack(item);
        stack.setDamageValue(Math.max(0, stack.getMaxDamage() - 1));
        return stack;
    }

    /**
     * A single {@code item} enchanted with {@code level} of {@code enchantment}. Resolve the
     * holder from a live registry access (e.g. inside {@link ClientWorld#computeOnServerPlayer})
     * so the dynamic-registry enchantment binds correctly.
     */
    public static ItemStack enchanted(Item item, Holder<Enchantment> enchantment, int level) {
        ItemStack stack = new ItemStack(item);
        stack.enchant(enchantment, level);
        return stack;
    }
}
