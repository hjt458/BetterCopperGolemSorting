package dev.bettercoppergolemsorting.courage;

import net.minecraft.world.entity.LivingEntity;

/** A = self, B = reachable threats, C = environment/allies; only combatCourage is authoritative. */
public final class DefaultCourageCalculator implements CourageCalculator {
    @Override
    public CourageResult calculate(CourageInputs inputs, long gameTime) {
        float health = inputs.healthRatio();
        float damage = inputs.attackDamage();
        float damageTerm = (float) Math.tanh((damage - CourageTuning.BASE_DAMAGE) / CourageTuning.DAMAGE_SCALE)
                * CourageTuning.DAMAGE_WEIGHT;
        float rawSelf = inputs.data().baseCourage()
                + (2.0F * health - 1.0F) * CourageTuning.HEALTH_WEIGHT
                - (1.0F - health) * (1.0F - health) * CourageTuning.LOW_HEALTH_PENALTY
                + damageTerm;
        float self = (float) Math.tanh(rawSelf);

        float rawThreat = 0.0F;
        EnemyThreat primary = inputs.threats().primary();
        if (primary != null) {
            float finishFactor = finishFactor(primary.entity(), damage);
            rawThreat += threatValue(primary, inputs.data().threatSensitivity())
                    * (1.0F - CourageTuning.FINISH_RELIEF * finishFactor);
        }
        for (EnemyThreat secondary : inputs.threats().secondary()) {
            float proximity = 1.0F - 0.5F * (float) (secondary.distance() / ThreatScanner.SCAN_RADIUS);
            rawThreat += CourageTuning.SECONDARY_WEIGHT
                    * Math.max(0.0F, proximity)
                    * threatValue(secondary, inputs.data().threatSensitivity());
        }
        float threat = (float) Math.tanh(rawThreat);
        float environment = inputs.environment();
        float combat = CourageData.clamp(self - threat + environment);
        return new CourageResult(self, threat, environment, combat, CourageStage.from(combat), gameTime);
    }

    private static float threatValue(EnemyThreat enemy, float sensitivity) {
        float damage = (float) Math.tanh(enemy.attackDamage() / CourageTuning.DAMAGE_THREAT_SCALE)
                * CourageTuning.DAMAGE_THREAT_WEIGHT;
        damage += enemy.canReachMe() ? CourageTuning.CAN_REACH_PENALTY : 0.0F;
        damage += enemy.canHitNow() ? CourageTuning.CAN_HIT_PENALTY : 0.0F;
        return (float) Math.tanh(damage * sensitivity);
    }

    private static float finishFactor(LivingEntity enemy, float attackDamage) {
        if (attackDamage <= 0.0F) {
            return 0.0F;
        }
        float finishHealth = attackDamage * CourageTuning.FINISH_HITS;
        float factor = 1.0F - enemy.getHealth() / finishHealth;
        return Math.max(0.0F, Math.min(1.0F, factor));
    }
}
