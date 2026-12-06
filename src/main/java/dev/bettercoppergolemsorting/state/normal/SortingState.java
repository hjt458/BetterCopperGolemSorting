package dev.bettercoppergolemsorting.state.normal;

import dev.bettercoppergolemsorting.state.GolemState;
import dev.bettercoppergolemsorting.state.GolemStateHandler;
import dev.bettercoppergolemsorting.state.GolemStateMachine;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.animal.golem.CopperGolem;

/** Runs the existing transport behaviour for as long as it has a valid target. */
public final class SortingState implements GolemStateHandler {
    /** Safety valve for a transport path that never resolves; vanilla transport has no timeout. */
    private static final long MAX_SORTING_TICKS = 600L;

    @Override
    public void tick(GolemStateMachine machine, ServerLevel level, CopperGolem golem, long gameTime) {
        if (machine.ticksInState(gameTime) > MAX_SORTING_TICKS) {
            // Let the next normal brain tick pick up a ground item instead of retrying the same stall.
            machine.host().markSortingTargetUnreachable(golem);
            golem.getBrain().setMemory(MemoryModuleType.TRANSPORT_ITEMS_COOLDOWN_TICKS, 140);
            exitSorting(machine, level, golem, gameTime);
            return;
        }
        if (!machine.host().tickSorting(level, golem, gameTime)) {
            // Give PICKUP a turn before the next transport attempt can start again.
            golem.getBrain().setMemory(MemoryModuleType.TRANSPORT_ITEMS_COOLDOWN_TICKS, 140);
            exitSorting(machine, level, golem, gameTime);
        }
    }

    private static void exitSorting(
            GolemStateMachine machine, ServerLevel level, CopperGolem golem, long gameTime) {
        if (!golem.getMainHandItem().isEmpty()) {
            machine.beginCarrying(gameTime);
            machine.transitionTo(GolemState.DELIVERING, level, golem, gameTime);
        } else {
            machine.clearCarrying();
            machine.transitionTo(GolemState.IDLE, level, golem, gameTime);
        }
    }

    @Override
    public void onExit(GolemStateMachine machine, ServerLevel level, CopperGolem golem, long gameTime) {
        machine.host().stopSorting(level, golem, gameTime);
    }
}
