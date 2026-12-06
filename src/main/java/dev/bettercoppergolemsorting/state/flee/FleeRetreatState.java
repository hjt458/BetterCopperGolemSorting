package dev.bettercoppergolemsorting.state.flee;

import dev.bettercoppergolemsorting.courage.CourageTuning;
import dev.bettercoppergolemsorting.courage.EnemyThreat;
import dev.bettercoppergolemsorting.courage.ThreatScanner;
import dev.bettercoppergolemsorting.courage.ThreatSnapshot;
import dev.bettercoppergolemsorting.state.GolemState;
import dev.bettercoppergolemsorting.state.GolemStateHandler;
import dev.bettercoppergolemsorting.state.GolemStateMachine;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import net.minecraft.world.phys.Vec3;

/** Minimal 3b-3 retreat: move away from the primary threat for up to 400 ticks, then exit. */
public final class FleeRetreatState implements GolemStateHandler {
    @Override
    public void onEnter(GolemStateMachine machine, ServerLevel level, CopperGolem golem, long gameTime) {
        machine.host().stopAllWork(level, golem, gameTime);
        LivingEntity threat = primary(machine, level, golem);
        if (threat == null) {
            machine.transitionTo(GolemState.EXIT_FLEE, level, golem, gameTime);
            return;
        }
        machine.setCombatTarget(threat);
        Vec3 away = golem.position().subtract(threat.position());
        if (away.lengthSqr() < 1.0E-4D) {
            away = new Vec3(1.0D, 0.0D, 0.0D);
        }
        Vec3 destination = golem.position().add(away.normalize().scale(12.0D));
        golem.getNavigation().moveTo(destination.x, destination.y, destination.z, 1.25D);
    }

    @Override
    public void tick(GolemStateMachine machine, ServerLevel level, CopperGolem golem, long gameTime) {
        LivingEntity threat = machine.combatTarget();
        if (threat == null
                || !threat.isAlive()
                || threat.isRemoved()
                || machine.ticksInState(gameTime) >= CourageTuning.FLEE_MAX_TICKS) {
            machine.transitionTo(GolemState.EXIT_FLEE, level, golem, gameTime);
        }
    }

    @Override
    public void onExit(GolemStateMachine machine, ServerLevel level, CopperGolem golem, long gameTime) {
        golem.getNavigation().stop();
        machine.setCombatTarget(null);
    }

    private static LivingEntity primary(GolemStateMachine machine, ServerLevel level, CopperGolem golem) {
        ThreatSnapshot snapshot = ThreatScanner.scan(level, golem, machine.alertCandidate());
        EnemyThreat primary = snapshot.primary();
        return primary == null ? null : primary.entity();
    }
}
