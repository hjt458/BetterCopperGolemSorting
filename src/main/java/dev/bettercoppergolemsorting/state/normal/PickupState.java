package dev.bettercoppergolemsorting.state.normal;

import dev.bettercoppergolemsorting.state.GolemState;
import dev.bettercoppergolemsorting.state.GolemStateHandler;
import dev.bettercoppergolemsorting.state.GolemStateMachine;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.animal.golem.CopperGolem;

/** Runs the existing ground-pickup behaviour, one item at a time. */
public final class PickupState implements GolemStateHandler {
    /** Safety valve for a pickup path that never resolves. */
    private static final long MAX_PICKUP_TICKS = 200L;

    @Override
    public void tick(GolemStateMachine machine, ServerLevel level, CopperGolem golem, long gameTime) {
        if (machine.ticksInState(gameTime) > MAX_PICKUP_TICKS) {
            exitPickup(machine, level, golem, gameTime);
            return;
        }
        if (!machine.host().tickPickup(level, golem, gameTime)) {
            exitPickup(machine, level, golem, gameTime);
        }
    }

    private static void exitPickup(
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
        machine.host().stopPickup(level, golem, gameTime);
    }
}
