package dev.bettercoppergolemsorting.state.combat;

import dev.bettercoppergolemsorting.courage.EnemyThreat;
import dev.bettercoppergolemsorting.courage.ThreatScanner;
import dev.bettercoppergolemsorting.courage.ThreatSnapshot;
import dev.bettercoppergolemsorting.state.GolemState;
import dev.bettercoppergolemsorting.state.GolemStateHandler;
import dev.bettercoppergolemsorting.state.GolemStateMachine;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import net.minecraft.world.item.component.SwingAnimation;

/**
 * Minimal 3b-3 combat loop: keep one primary target, walk into melee range and use vanilla
 * {@code doHurtTarget}. Weapon search/return and the client swing state are later 3b/3c work.
 */
public final class CombatState implements GolemStateHandler {
    private static final int ATTACK_INTERVAL_TICKS = 20;
    private static final double APPROACH_DISTANCE_SQR = 9.0;
    private static final int STRENGTH_TICKS = 20 * 20;

    @Override
    public void onEnter(GolemStateMachine machine, ServerLevel level, CopperGolem golem, long gameTime) {
        machine.host().stopAllWork(level, golem, gameTime);
        LivingEntity target = machine.alertCandidate();
        if (!isValidTarget(golem, target)) {
            target = primaryTarget(machine, level, golem);
        }
        if (target == null) {
            machine.transitionTo(GolemState.IDLE, level, golem, gameTime);
            return;
        }
        golem.addEffect(new MobEffectInstance(MobEffects.STRENGTH, STRENGTH_TICKS, 1));
        machine.setCombatTarget(target);
        machine.setNextAttackTick(gameTime);
    }

    @Override
    public void tick(GolemStateMachine machine, ServerLevel level, CopperGolem golem, long gameTime) {
        LivingEntity target = machine.combatTarget();
        if (!isValidTarget(golem, target)) {
            target = primaryTarget(machine, level, golem);
            if (target == null) {
                machine.transitionTo(GolemState.IDLE, level, golem, gameTime);
                return;
            }
            machine.setCombatTarget(target);
            machine.setNextAttackTick(gameTime);
        }

        golem.getLookControl().setLookAt(target, 30.0F, 30.0F);
        if (golem.distanceToSqr(target) > APPROACH_DISTANCE_SQR || !golem.getSensing().hasLineOfSight(target)) {
            golem.getNavigation().moveTo(target, 1.0D);
            return;
        }

        golem.getNavigation().stop();
        if (gameTime >= machine.nextAttackTick()) {
            golem.doHurtTarget(level, target);
            golem.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT);
            machine.setNextAttackTick(gameTime + ATTACK_INTERVAL_TICKS);
        }
    }

    @Override
    public void onExit(GolemStateMachine machine, ServerLevel level, CopperGolem golem, long gameTime) {
        golem.getNavigation().stop();
        machine.setCombatTarget(null);
    }

    private static LivingEntity primaryTarget(
            GolemStateMachine machine, ServerLevel level, CopperGolem golem) {
        ThreatSnapshot snapshot = ThreatScanner.scan(level, golem, machine.alertCandidate());
        EnemyThreat primary = snapshot.primary();
        return primary == null ? null : primary.entity();
    }

    private static boolean isValidTarget(CopperGolem golem, LivingEntity target) {
        return target != null
                && target.isAlive()
                && !target.isRemoved()
                && target.level() == golem.level();
    }
}
