package dev.bettercoppergolemsorting.state.combat;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;

/**
 * Where a borrowed combat weapon came from. The record is in-memory only for the current combat
 * episode; it is not persisted across reloads in 3b-4a.
 */
public record WeaponSource(BlockPos containerPos, int slot, ItemStack originalStack) {
    public WeaponSource {
        containerPos = containerPos.immutable();
        originalStack = originalStack.copy();
    }

    @Override
    public ItemStack originalStack() {
        return originalStack.copy();
    }
}
