package dev.bettercoppergolemsorting.state.flee;

import dev.bettercoppergolemsorting.courage.CourageScheduler;
import dev.bettercoppergolemsorting.courage.CourageTuning;
import dev.bettercoppergolemsorting.courage.EnemyThreat;
import dev.bettercoppergolemsorting.courage.ThreatScanner;
import dev.bettercoppergolemsorting.courage.ThreatSnapshot;
import dev.bettercoppergolemsorting.state.GolemState;
import dev.bettercoppergolemsorting.state.GolemStateHandler;
import dev.bettercoppergolemsorting.state.GolemStateMachine;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.animal.golem.CopperGolem;

/** Leaves the flee episode; a still-present threat goes back to ALERT instead of IDLE. */
public final class ExitFleeState implements GolemStateHandler {
    @Override
    public void onEnter(GolemStateMachine machine, ServerLevel level, CopperGolem golem, long gameTime) {
        golem.getNavigation().stop();
        machine.host().stopAllWork(level, golem, gameTime);
        ThreatSnapshot snapshot = ThreatScanner.scan(level, golem, machine.alertCandidate());
        EnemyThreat primary = snapshot.primary();
        if (primary != null && machine.fleeElapsed(gameTime) < CourageTuning.FLEE_MIN_TICKS) {
            machine.setCombatTarget(primary.entity());
            machine.transitionTo(GolemState.FLEE_RETREAT, level, golem, gameTime);
            return;
        }
        CourageScheduler.clear(golem);
        if (primary != null) {
            machine.setCombatTarget(primary.entity());
            machine.setAlertCandidate(primary.entity());
            machine.transitionTo(GolemState.ALERT, level, golem, gameTime);
            return;
        }
        machine.setCombatTarget(null);
        machine.transitionTo(GolemState.IDLE, level, golem, gameTime);
    }

    @Override
    public void tick(GolemStateMachine machine, ServerLevel level, CopperGolem golem, long gameTime) {}
}
