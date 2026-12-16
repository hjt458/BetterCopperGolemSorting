package dev.bettercoppergolemsorting.state.normal;

import dev.bettercoppergolemsorting.state.GolemState;
import dev.bettercoppergolemsorting.state.GolemStateHandler;
import dev.bettercoppergolemsorting.state.GolemStateMachine;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.animal.golem.CopperGolem;

/**
 * Nothing to do. Sorting is evaluated before pickup so a chest job always wins over a ground item.
 */
public final class IdleState implements GolemStateHandler {
    @Override
    public void tick(GolemStateMachine machine, ServerLevel level, CopperGolem golem, long gameTime) {
        if (machine.weaponSource() != null) {
            if (machine.hasBorrowedWeapon(golem)) {
                // A borrowed combat weapon is never cargo: wait for the next alert or flee.
                machine.clearCarrying();
                return;
            }
            // The weapon broke or the hand changed; the source is stale.
            machine.setWeaponSource(null);
        }
        if (!golem.getMainHandItem().isEmpty()) {
            machine.beginCarrying(gameTime);
            machine.transitionTo(GolemState.DELIVERING, level, golem, gameTime);
            return;
        }
        machine.clearCarrying();
        if (machine.host().tryStartSorting(level, golem, gameTime)) {
            machine.transitionTo(GolemState.SORTING, level, golem, gameTime);
            return;
        }
        if (machine.host().tryStartPickup(level, golem, gameTime)) {
            machine.transitionTo(GolemState.PICKUP, level, golem, gameTime);
        }
    }
}
