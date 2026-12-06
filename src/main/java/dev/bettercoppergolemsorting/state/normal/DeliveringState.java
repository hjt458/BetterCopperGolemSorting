package dev.bettercoppergolemsorting.state.normal;

import dev.bettercoppergolemsorting.state.GolemState;
import dev.bettercoppergolemsorting.state.GolemStateHandler;
import dev.bettercoppergolemsorting.state.GolemStateMachine;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;

/**
 * Keeps a carried item in the work episode until it reaches a container.
 *
 * <p>This is deliberately its own state: both {@code PICKUP} and {@code SORTING} can stop while the
 * golem still holds an item. Returning to {@code IDLE} at that point would make the episode look
 * finished even though the item was never deposited.
 */
public final class DeliveringState implements GolemStateHandler {
    /** Give up carrying if no container can be reached for this long. */
    private static final long MAX_CARRY_TICKS = 600L;
    /** Do not hammer the transport search every tick while no target exists. */
    private static final long RETRY_INTERVAL_TICKS = 140L;

    @Override
    public void tick(GolemStateMachine machine, ServerLevel level, CopperGolem golem, long gameTime) {
        ItemStack carried = golem.getMainHandItem();
        if (carried.isEmpty()) {
            machine.clearCarrying();
            machine.transitionTo(GolemState.IDLE, level, golem, gameTime);
            return;
        }

        machine.beginCarrying(gameTime);
        long ticks = machine.carryingTicks(gameTime);
        if (ticks > MAX_CARRY_TICKS) {
            dropCarried(level, golem);
            machine.clearCarrying();
            machine.transitionTo(GolemState.IDLE, level, golem, gameTime);
            return;
        }

        if (ticks % RETRY_INTERVAL_TICKS != 0) {
            return;
        }
        if (machine.host().tryStartSorting(level, golem, gameTime)) {
            if (machine.host().tickSorting(level, golem, gameTime)) {
                machine.transitionTo(GolemState.SORTING, level, golem, gameTime);
            } else {
                machine.host().stopSorting(level, golem, gameTime);
            }
        }
    }

    private static void dropCarried(ServerLevel level, CopperGolem golem) {
        ItemStack stack = golem.getMainHandItem().copy();
        golem.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        ItemEntity dropped = golem.spawnAtLocation(level, stack);
        if (dropped != null) {
            dropped.setThrower(golem);
            dropped.setPickUpDelay(40);
        }
        golem.getBrain().setMemory(MemoryModuleType.TRANSPORT_ITEMS_COOLDOWN_TICKS, 140);
        golem.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
    }
}
