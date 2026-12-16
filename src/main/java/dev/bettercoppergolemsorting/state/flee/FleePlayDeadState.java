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
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import net.minecraft.world.phys.Vec3;

/** Plays dead in place for a short window; never turns into a statue. */
public final class FleePlayDeadState implements GolemStateHandler {
    private float healthAtEnter;

    @Override
    public void onEnter(GolemStateMachine machine, ServerLevel level, CopperGolem golem, long gameTime) {
        machine.markPlayDead(gameTime);
        machine.host().stopAllWork(level, golem, gameTime);
        stopInPlace(golem);
        healthAtEnter = golem.getHealth();
    }

    @Override
    public void tick(GolemStateMachine machine, ServerLevel level, CopperGolem golem, long gameTime) {
        stopInPlace(golem);
        CourageRefreshReason reason = CourageScheduler.pollFlee(golem, gameTime);
        if (reason != null) {
            CourageService.refresh(golem, reason, machine.combatTarget());
        }
        if (machine.fleeElapsed(gameTime) >= CourageTuning.FLEE_MAX_TICKS) {
            machine.transitionTo(GolemState.EXIT_FLEE, level, golem, gameTime);
            return;
        }
        if (golem.getHealth() + 1.0E-4F < healthAtEnter) {
            machine.setRetreatMinTicks(0);
            machine.transitionTo(GolemState.FLEE_RETREAT, level, golem, gameTime);
            return;
        }
        if (machine.ticksInState(gameTime) < CourageTuning.PLAY_DEAD_TICKS) {
            return;
        }
        LivingEntity threat = currentThreat(machine, level, golem);
        if (threat == null) {
            machine.setRetreatMinTicks(0);
            machine.transitionTo(GolemState.EXIT_FLEE, level, golem, gameTime);
        } else {
            machine.setRetreatMinTicks(CourageTuning.PLAY_DEAD_RETREAT_TICKS);
            machine.transitionTo(GolemState.FLEE_RETREAT, level, golem, gameTime);
        }
    }

    @Override
    public void onExit(GolemStateMachine machine, ServerLevel level, CopperGolem golem, long gameTime) {
        golem.getNavigation().stop();
        golem.setDeltaMovement(Vec3.ZERO);
    }

    private static void stopInPlace(CopperGolem golem) {
        golem.getNavigation().stop();
        golem.setDeltaMovement(Vec3.ZERO);
        golem.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
        golem.getBrain().eraseMemory(MemoryModuleType.LOOK_TARGET);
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
