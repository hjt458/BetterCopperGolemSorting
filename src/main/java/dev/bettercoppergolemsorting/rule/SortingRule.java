package dev.bettercoppergolemsorting.rule;

import dev.bettercoppergolemsorting.sort.CreativeTabIndex;
import java.util.List;
import org.jetbrains.annotations.Nullable;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * One sorting rule: "items matching {@link #matchesItem} form one strategy, and their slot range is
 * {@code slotFrom..slotTo} with at most {@code maxPerSlot} per slot".
 *
 * <p>Rules no longer name a destination block. A container's strategy is derived from what it already
 * holds ({@link dev.bettercoppergolemsorting.sort.StrategyResolver}), so the player decides what a chest is
 * for by putting the first item into it.
 */
public final class SortingRule {
    private final Identifier id;
    private final int priority;
    private final List<Item> items;
    @Nullable
    private final TagKey<Item> itemTag;
    /** Vanilla creative tab id (e.g. {@code minecraft:building_blocks}), or null. */
    @Nullable
    private final Identifier creativeTab;
    private final int slotFrom;
    private final int slotTo;
    private final int maxPerSlot;
    private final Fallback fallback;

    public SortingRule(
            Identifier id,
            int priority,
            List<Item> items,
            @Nullable TagKey<Item> itemTag,
            @Nullable Identifier creativeTab,
            int slotFrom,
            int slotTo,
            int maxPerSlot,
            Fallback fallback) {
        if (items.isEmpty() && itemTag == null && creativeTab == null) {
            throw new IllegalArgumentException(
                    "rule " + id + " matches no item (add match.item, match.items, match.tag or match.creative_tab)");
        }
        if (slotFrom < 0 || slotTo < slotFrom) {
            throw new IllegalArgumentException("rule " + id + " has an invalid slot range " + slotFrom + ".." + slotTo);
        }
        if (maxPerSlot < 1) {
            throw new IllegalArgumentException("rule " + id + " has max_per_slot " + maxPerSlot + ", must be at least 1");
        }

        this.id = id;
        this.priority = priority;
        this.items = List.copyOf(items);
        this.itemTag = itemTag;
        this.creativeTab = creativeTab;
        this.slotFrom = slotFrom;
        this.slotTo = slotTo;
        this.maxPerSlot = maxPerSlot;
        this.fallback = fallback;
    }

    public Identifier id() {
        return id;
    }

    public int priority() {
        return priority;
    }

    public int slotFrom() {
        return slotFrom;
    }

    public int slotTo() {
        return slotTo;
    }

    public int maxPerSlot() {
        return maxPerSlot;
    }

    public Fallback fallback() {
        return fallback;
    }

    /** The creative tab this rule classifies by, or null when it matches by item/tag only. */
    @Nullable
    public Identifier creativeTab() {
        return creativeTab;
    }

    public boolean matchesItem(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        if (!items.isEmpty() && items.contains(stack.getItem())) {
            return true;
        }
        if (itemTag != null && stack.is(holder -> holder.is(itemTag))) {
            return true;
        }
        return creativeTab != null && CreativeTabIndex.matches(creativeTab, stack);
    }

    public boolean slotAllowed(int index) {
        return index >= slotFrom && index <= slotTo;
    }

    /** The stack size a single slot may hold under this rule. */
    public int slotLimit(ItemStack sample) {
        return Math.min(maxPerSlot, sample.getMaxStackSize());
    }

    @Override
    public String toString() {
        return "SortingRule[" + id + ", priority=" + priority + ", slots=" + slotFrom + ".." + slotTo
                + ", maxPerSlot=" + maxPerSlot + ", creativeTab=" + creativeTab + ", fallback=" + fallback + "]";
    }
}
