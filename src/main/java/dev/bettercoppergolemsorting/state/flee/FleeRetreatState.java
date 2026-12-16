package dev.bettercoppergolemsorting.state.flee;

import dev.bettercoppergolemsorting.courage.CourageRefreshReason;
import dev.bettercoppergolemsorting.courage.CourageScheduler;
import dev.bettercoppergolemsorting.courage.CourageService;
import dev.bettercoppergolemsorting.courage.CourageTuning;
import dev.bettercoppergolemsorting.courage.EnemyThreat;
import dev.bettercoppergolemsorting.courage.ThreatScanner;
import dev.bettercoppergolemsorting.courage.ThreatSnapshot;
import dev.bettercoppergolemsorting.state.GolemState;
import dev.bettercoppergolemsorting.state.GolemStateHandler;
import dev.bettercoppergolemsorting.state.GolemStateMachine;
import dev.bettercoppergolemsorting.state.alert.AlertPathProbe;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import net.minecraft.world.phys.Vec3;

/** Moves away from the primary threat for up to 400 ticks, retrying at most three escape points. */
public final class FleeRetreatState implements GolemStateHandler {
    private static final double RETREAT_MIN_DISTANCE = 12.0D;
    private static final int RETREAT_DIRECTIONS = 8;

    private int retries;
    private int minTicks;

    @Override
    public void onEnter(GolemStateMachine machine, ServerLevel level, CopperGolem golem, long gameTime) {
        machine.markRetreated();
        machine.host().stopAllWork(level, golem, gameTime);
        retries = 0;
        minTicks = machine.retreatMinTicks();
        machine.setRetreatMinTicks(0);
        LivingEntity threat = currentThreat(machine, level, golem);
        if (threat == null) {
            machine.transitionTo(GolemState.EXIT_FLEE, level, golem, gameTime);
            return;
        }
        machine.setCombatTarget(threat);
        if (!moveAway(machine, level, golem, threat, gameTime) && minTicks <= 0) {
            enterPlayDeadOrExit(machine, level, golem, gameTime);
        }
    }

    @Override
    public void tick(GolemStateMachine machine, ServerLevel level, CopperGolem golem, long gameTime) {
        CourageRefreshReason reason = CourageScheduler.pollFlee(golem, gameTime);
        if (reason != null) {
            CourageService.refresh(golem, reason, machine.combatTarget());
        }
        if (machine.fleeElapsed(gameTime) >= CourageTuning.FLEE_MAX_TICKS) {
            machine.transitionTo(GolemState.EXIT_FLEE, level, golem, gameTime);
            return;
        }
        if (machine.ticksInState(gameTime) < minTicks) {
            return;
        }
        LivingEntity threat = currentThreat(machine, level, golem);
        if (threat == null) {
            machine.transitionTo(GolemState.EXIT_FLEE, level, golem, gameTime);
            return;
        }
        if (threat == machine.combatTarget() && !golem.getNavigation().isDone()) {
            return;
        }
        if (retries >= CourageTuning.RETREAT_RETRY_LIMIT) {
            enterPlayDeadOrExit(machine, level, golem, gameTime);
            return;
        }
        retries++;
        if (!moveAway(machine, level, golem, threat, gameTime)) {
            enterPlayDeadOrExit(machine, level, golem, gameTime);
        }
    }

    @Override
    public void onExit(GolemStateMachine machine, ServerLevel level, CopperGolem golem, long gameTime) {
        golem.getNavigation().stop();
    }

    private static boolean moveAway(
            GolemStateMachine machine, ServerLevel level, CopperGolem golem, LivingEntity threat, long gameTime) {
        Vec3 away = golem.position().subtract(threat.position());
        if (away.lengthSqr() < 1.0E-4D) {
            away = new Vec3(1.0D, 0.0D, 0.0D);
        }
        away = away.normalize();
        double baseAngle = Math.atan2(away.z, away.x);
        for (int i = 0; i < RETREAT_DIRECTIONS; i++) {
            double angle = baseAngle + (i * Math.PI * 2.0D / RETREAT_DIRECTIONS);
            double distance = RETREAT_MIN_DISTANCE + (i % 3) * 2.0D;
            double x = golem.getX() + Math.cos(angle) * distance;
            double z = golem.getZ() + Math.sin(angle) * distance;
            BlockPos target = BlockPos.containing(x, golem.getY(), z);
            if (!AlertPathProbe.canReach(level, golem, target)) {
                continue;
            }
            if (golem.getNavigation().moveTo(x, golem.getY(), z, 1.25D)) {
                return true;
            }
        }
        return false;
    }

    private static void enterPlayDeadOrExit(
            GolemStateMachine machine, ServerLevel level, CopperGolem golem, long gameTime) {
        if (machine.canPlayDead(gameTime)) {
            machine.transitionTo(GolemState.FLEE_PLAY_DEAD, level, golem, gameTime);
        } else {
            machine.transitionTo(GolemState.EXIT_FLEE, level, golem, gameTime);
        }
    }

    private static LivingEntity currentThreat(GolemStateMachine machine, ServerLevel level, CopperGolem golem) {
        LivingEntity target = machine.combatTarget();
        if (target != null && target.isAlive() && !target.isRemoved() && target.level() == level) {
            return target;
        }
        ThreatSnapshot snapshot = ThreatScanner.scan(level, golem, machine.alertCandidate());
        EnemyThreat primary = snapshot.primary();
        if (primary == null) {
            return null;
        }
        machine.setCombatTarget(primary.entity());
        return primary.entity();
    }
}
