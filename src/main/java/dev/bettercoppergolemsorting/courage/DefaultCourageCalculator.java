package dev.bettercoppergolemsorting.courage;

import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.golem.CopperGolem;

/**
 * 3b-1 self term. Threat (B) and environment (C) are deliberately left at zero until the
 * {@code ThreatScanner} and environment collector land; keeping them in the result now makes the
 * debug output stable while those pieces are added.
 */
public final class DefaultCourageCalculator implements CourageCalculator {
    @Override
    public CourageResult calculate(CopperGolem golem, CourageData data, long gameTime) {
        float healthRatio = golem.getMaxHealth() <= 0.0F ? 0.0F : golem.getHealth() / golem.getMaxHealth();
        healthRatio = Math.max(0.0F, Math.min(1.0F, healthRatio));

        var attackAttribute = golem.getAttribute(Attributes.ATTACK_DAMAGE);
        float attackDamage = attackAttribute == null ? 1.0F : (float) attackAttribute.getValue();
        float damageTerm = (float) Math.tanh((attackDamage - CourageTuning.BASE_DAMAGE) / CourageTuning.DAMAGE_SCALE)
                * CourageTuning.DAMAGE_WEIGHT;

        float rawSelf = data.baseCourage()
                + (2.0F * healthRatio - 1.0F) * CourageTuning.HEALTH_WEIGHT
                - (1.0F - healthRatio) * (1.0F - healthRatio) * CourageTuning.LOW_HEALTH_PENALTY
                + damageTerm;

        float self = (float) Math.tanh(rawSelf);
        // TODO 3b-2: replace these zeroes with ThreatScanner's F(B) and the environment/ally C.
        float threat = 0.0F;
        float environment = 0.0F;
        float combat = CourageData.clamp(self - threat + environment);
        return new CourageResult(self, threat, environment, combat, CourageStage.from(combat), gameTime);
    }
}
