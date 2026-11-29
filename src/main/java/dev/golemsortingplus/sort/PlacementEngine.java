package dev.golemsortingplus.sort;

import dev.golemsortingplus.rule.SortingRule;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;

/**
 * Places the held stack into a container following the {@code merge_first} strategy:
 * top up existing matching stacks (respecting {@code max_per_slot}) before using empty slots.
 */
public final class PlacementEngine {
    private PlacementEngine() {}

    /** Whether at least one allowed slot can take at least one item of {@code hand}. */
    public static boolean canAccept(Container container, ItemStack hand, SortingRule rule) {
        int lastSlot = lastSlot(container, rule);
        for (int slot = rule.slotFrom(); slot <= lastSlot; slot++) {
            ItemStack existing = container.getItem(slot);
            if (existing.isEmpty()) {
                return true;
            }
            if (ItemStack.isSameItemSameComponents(existing, hand) && existing.getCount() < limitOf(existing, rule)) {
                return true;
            }
        }
        return false;
    }

    /** Whether every non-empty slot already holds an item this rule accepts (an empty container passes). */
    public static boolean contentsMatchRule(Container container, SortingRule rule) {
        int lastSlot = lastSlot(container, rule);
        for (int slot = rule.slotFrom(); slot <= lastSlot; slot++) {
            ItemStack existing = container.getItem(slot);
            if (!existing.isEmpty() && !rule.matchesItem(existing)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Moves as much of {@code hand} into {@code container} as the rule allows.
     *
     * @return the remaining stack (the same instance, possibly empty)
     */
    public static ItemStack place(Container container, ItemStack hand, SortingRule rule) {
        int lastSlot = lastSlot(container, rule);

        // 1) top up existing stacks that hold the same item
        for (int slot = rule.slotFrom(); slot <= lastSlot && !hand.isEmpty(); slot++) {
            ItemStack existing = container.getItem(slot);
            if (existing.isEmpty() || !ItemStack.isSameItemSameComponents(existing, hand)) {
                continue;
            }
            int limit = limitOf(existing, rule);
            if (existing.getCount() >= limit) {
                continue;
            }
            int moved = Math.min(limit - existing.getCount(), hand.getCount());
            ItemStack updated = existing.copy();
            updated.setCount(existing.getCount() + moved);
            container.setItem(slot, updated);
            hand.setCount(hand.getCount() - moved);
        }

        // 2) then fill empty slots
        for (int slot = rule.slotFrom(); slot <= lastSlot && !hand.isEmpty(); slot++) {
            if (!container.getItem(slot).isEmpty()) {
                continue;
            }
            int moved = Math.min(limitOf(hand, rule), hand.getCount());
            ItemStack placed = hand.copy();
            placed.setCount(moved);
            container.setItem(slot, placed);
            hand.setCount(hand.getCount() - moved);
        }

        return hand.isEmpty() ? ItemStack.EMPTY : hand;
    }

    /**
     * Places {@code hand} into {@code container} without any rule constraints: top up matching
     * stacks up to the item's own stack size, then use the first empty slots. Used by
     * {@code fallback: return_to_source}, where the copper chest is a plain drop-off and must not be
     * restricted by {@code max_per_slot} or {@code slots}.
     *
     * @return the remaining stack (the same instance, possibly empty)
     */
    public static ItemStack placeLoose(Container container, ItemStack hand) {
        int size = container.getContainerSize();

        for (int slot = 0; slot < size && !hand.isEmpty(); slot++) {
            ItemStack existing = container.getItem(slot);
            if (existing.isEmpty() || !ItemStack.isSameItemSameComponents(existing, hand)) {
                continue;
            }
            int limit = existing.getMaxStackSize();
            if (existing.getCount() >= limit) {
                continue;
            }
            int moved = Math.min(limit - existing.getCount(), hand.getCount());
            ItemStack updated = existing.copy();
            updated.setCount(existing.getCount() + moved);
            container.setItem(slot, updated);
            hand.setCount(hand.getCount() - moved);
        }

        for (int slot = 0; slot < size && !hand.isEmpty(); slot++) {
            if (!container.getItem(slot).isEmpty()) {
                continue;
            }
            int moved = Math.min(hand.getMaxStackSize(), hand.getCount());
            ItemStack placed = hand.copy();
            placed.setCount(moved);
            container.setItem(slot, placed);
            hand.setCount(hand.getCount() - moved);
        }

        return hand.isEmpty() ? ItemStack.EMPTY : hand;
    }

    private static int lastSlot(Container container, SortingRule rule) {
        return Math.min(rule.slotTo(), container.getContainerSize() - 1);
    }

    private static int limitOf(ItemStack sample, SortingRule rule) {
        return Math.max(1, rule.slotLimit(sample));
    }
}
