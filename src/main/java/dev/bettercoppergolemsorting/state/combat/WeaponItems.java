package dev.bettercoppergolemsorting.state.combat;

import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;

/** The melee tools a copper golem treats as a combat weapon. */
public final class WeaponItems {
    private WeaponItems() {}

    public static boolean isWeapon(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        return stack.is(ItemTags.SWORDS)
                || stack.is(ItemTags.AXES)
                || stack.is(ItemTags.PICKAXES)
                || stack.is(ItemTags.SHOVELS)
                || stack.is(ItemTags.HOES)
                || stack.has(DataComponents.TOOL);
    }

    /** Returns the first weapon slot, or {@code -1}. */
    public static int firstWeaponSlot(Container container) {
        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            if (isWeapon(container.getItem(slot))) {
                return slot;
            }
        }
        return -1;
    }
}
