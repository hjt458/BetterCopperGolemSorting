package dev.golemsortingplus.rule;

import java.util.List;
import org.jetbrains.annotations.Nullable;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * One sorting rule: "items matching {@link #matchesItem} belong into blocks matching
 * {@link #matchesBlock}, in slots {@code slotFrom..slotTo}, at most {@code maxPerSlot} per slot".
 */
public final class SortingRule {
    private final Identifier id;
    private final int priority;
    private final List<Item> items;
    @Nullable
    private final TagKey<Item> itemTag;
    private final List<Block> blocks;
    @Nullable
    private final TagKey<Block> blockTag;
    private final int slotFrom;
    private final int slotTo;
    private final int maxPerSlot;
    private final Fallback fallback;

    public SortingRule(
            Identifier id,
            int priority,
            List<Item> items,
            @Nullable TagKey<Item> itemTag,
            List<Block> blocks,
            @Nullable TagKey<Block> blockTag,
            int slotFrom,
            int slotTo,
            int maxPerSlot,
            Fallback fallback) {
        if (items.isEmpty() && itemTag == null) {
            throw new IllegalArgumentException("rule " + id + " matches no item (add match.item, match.items or match.tag)");
        }
        if (blocks.isEmpty() && blockTag == null) {
            throw new IllegalArgumentException("rule " + id + " has no destination block (add destination.block, destination.blocks or destination.tag)");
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
        this.blocks = List.copyOf(blocks);
        this.blockTag = blockTag;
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

    public boolean matchesItem(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        if (!items.isEmpty() && items.contains(stack.getItem())) {
            return true;
        }
        return itemTag != null && stack.is(holder -> holder.is(itemTag));
    }

    public boolean matchesBlock(BlockState state) {
        if (!blocks.isEmpty() && blocks.contains(state.getBlock())) {
            return true;
        }
        return blockTag != null && state.is(blockTag);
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
                + ", maxPerSlot=" + maxPerSlot + ", fallback=" + fallback + "]";
    }
}
