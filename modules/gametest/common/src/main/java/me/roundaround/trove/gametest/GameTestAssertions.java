package me.roundaround.trove.gametest;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Stack / inventory assertions for {@code @ClientGameTest} bodies — the read-side
 * complement to {@link ClientMenu}'s and {@link ClientWorld}'s snapshot helpers
 * ({@link ClientMenu#snapshot()}, {@link ClientWorld#inventorySnapshot()},
 * {@link ClientWorld#containerSnapshot}). Static and throws
 * {@link GameTestAssertionException} so a miss fails the test like any other.
 * Counterpart to the stat-only {@link TroveGameTestHelper}.
 */
public final class GameTestAssertions {
    private GameTestAssertions() {
    }

    /** Assert {@code actual} is exactly {@code count} of {@code expected}. */
    public static void assertItem(ItemStack actual, Item expected, int count) {
        if (actual.getItem() != expected || actual.getCount() != count) {
            throw new GameTestAssertionException(
                    "expected " + count + "x " + idOf(expected) + " but was " + describe(actual));
        }
    }

    /** Assert slot {@code index} of {@code inventory} holds exactly {@code count} of {@code expected}. */
    public static void assertSlot(List<ItemStack> inventory, int index, Item expected, int count) {
        requireIndex(inventory, index);
        assertItem(inventory.get(index), expected, count);
    }

    /** Assert slot {@code index} of {@code inventory} is empty. */
    public static void assertEmpty(List<ItemStack> inventory, int index) {
        requireIndex(inventory, index);
        ItemStack stack = inventory.get(index);
        if (!stack.isEmpty()) {
            throw new GameTestAssertionException("expected slot " + index + " empty but held " + describe(stack));
        }
    }

    /** Assert {@code item} totals {@code totalCount} across all of {@code inventory} (multiset, slot-agnostic). */
    public static void assertContains(List<ItemStack> inventory, Item item, int totalCount) {
        int actual = 0;
        for (ItemStack stack : inventory) {
            if (stack.getItem() == item) {
                actual += stack.getCount();
            }
        }
        if (actual != totalCount) {
            throw new GameTestAssertionException(
                    "expected " + totalCount + "x " + idOf(item) + " across inventory but found " + actual);
        }
    }

    /** Assert {@code a} and {@code b} carry equal data components (count and item ignored). */
    public static void assertSameComponents(ItemStack a, ItemStack b) {
        if (!a.getComponents().equals(b.getComponents())) {
            throw new GameTestAssertionException(
                    "components differ: " + a.getComponents() + " vs " + b.getComponents());
        }
    }

    /**
     * Assert the {@code (item, components) -> count} multiset is identical before and after —
     * the anti-dup / anti-loss invariant. Slot layout is ignored; only what items exist and how
     * many. Stacks compare by {@link ItemStack#isSameItemSameComponents} so enchantments / damage
     * count as distinct from a plain stack of the same item.
     */
    public static void assertConserved(List<ItemStack> before, List<ItemStack> after) {
        List<ItemStack> remaining = new ArrayList<>();
        for (ItemStack stack : after) {
            if (!stack.isEmpty()) {
                remaining.add(stack.copy());
            }
        }
        for (ItemStack want : before) {
            if (want.isEmpty()) {
                continue;
            }
            int need = want.getCount();
            for (ItemStack have : remaining) {
                if (need == 0) {
                    break;
                }
                if (have.getCount() > 0 && ItemStack.isSameItemSameComponents(want, have)) {
                    int take = Math.min(need, have.getCount());
                    have.shrink(take);
                    need -= take;
                }
            }
            if (need != 0) {
                throw new GameTestAssertionException("conservation: missing " + need + "x " + describe(want));
            }
        }
        int leftover = 0;
        for (ItemStack stack : remaining) {
            leftover += stack.getCount();
        }
        if (leftover != 0) {
            throw new GameTestAssertionException("conservation: " + leftover + " extra item(s) appeared");
        }
    }

    private static void requireIndex(List<ItemStack> inventory, int index) {
        if (index < 0 || index >= inventory.size()) {
            throw new GameTestAssertionException("slot " + index + " out of range (size " + inventory.size() + ")");
        }
    }

    private static String describe(ItemStack stack) {
        return stack.isEmpty() ? "<empty>" : stack.getCount() + "x " + idOf(stack.getItem());
    }

    private static String idOf(Item item) {
        return BuiltInRegistries.ITEM.getKey(item).toString();
    }
}
