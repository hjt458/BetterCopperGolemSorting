package dev.bettercoppergolemsorting.courage;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import org.jetbrains.annotations.Nullable;

/** Collects the data model once; it must not calculate or change state. */
public final class CourageCollector {
    private CourageCollector() {}

    public static CourageInputs collect(
            ServerLevel level, CopperGolem golem, @Nullable LivingEntity alertCandidate) {
        CourageData data = CourageService.get(golem);
        float healthRatio = golem.getMaxHealth() <= 0.0F ? 0.0F : golem.getHealth() / golem.getMaxHealth();
        healthRatio = Math.max(0.0F, Math.min(1.0F, healthRatio));
        var attackAttribute = golem.getAttribute(Attributes.ATTACK_DAMAGE);
        float attackDamage = attackAttribute == null ? 1.0F : (float) attackAttribute.getValue();
        ThreatSnapshot threats = ThreatScanner.scan(level, golem, alertCandidate);
        float environment = EnvironmentCourage.collect(level, golem);
        return new CourageInputs(data, healthRatio, attackDamage, threats, environment);
    }
}
