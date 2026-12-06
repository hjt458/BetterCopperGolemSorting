package dev.bettercoppergolemsorting.courage;

import dev.bettercoppergolemsorting.state.alert.AlertPathProbe;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

/**
 * Collects enemies around a golem. The primary slot is the alert candidate (or the golem's current
 * attack target); secondaries are only enemies whose target is this golem.
 */
public final class ThreatScanner {
    public static final double SCAN_RADIUS = 20.0;
    public static final int MAX_SECONDARY = 8;

    private ThreatScanner() {}

    public static ThreatSnapshot scan(ServerLevel level, CopperGolem golem, @Nullable LivingEntity candidate) {
        LivingEntity primary = validEnemy(candidate, golem) ? candidate : null;
        if (primary == null) {
            primary = golem.getBrain().getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null);
        }
        if (primary == null) {
            primary = golem.getTarget();
        }
        if (!validEnemy(primary, golem)) {
            primary = null;
        }

        AABB area = golem.getBoundingBox().inflate(SCAN_RADIUS);
        List<LivingEntity> candidates = level.getEntitiesOfClass(
                LivingEntity.class,
                area,
                entity -> validEnemy(entity, golem) && isTargeting(entity, golem));
        candidates.sort(Comparator.comparingDouble(entity -> entity.distanceToSqr(golem)));

        List<EnemyThreat> secondary = new ArrayList<>(MAX_SECONDARY);
        for (LivingEntity entity : candidates) {
            if (entity == primary || secondary.size() >= MAX_SECONDARY) {
                continue;
            }
            secondary.add(toThreat(level, golem, entity));
        }
        EnemyThreat primaryThreat = primary == null ? null : toThreat(level, golem, primary);
        return new ThreatSnapshot(primaryThreat, secondary);
    }

    private static EnemyThreat toThreat(ServerLevel level, CopperGolem golem, LivingEntity enemy) {
        var attribute = enemy.getAttribute(Attributes.ATTACK_DAMAGE);
        float damage = attribute == null ? 1.0F : (float) attribute.getValue();
        double distance = Math.sqrt(enemy.distanceToSqr(golem));
        boolean canHit = enemy.distanceToSqr(golem) <= 9.0 && golem.hasLineOfSight(enemy);
        return new EnemyThreat(enemy, distance, damage, AlertPathProbe.canReach(level, enemy, golem), canHit);
    }

    public static boolean validEnemy(@Nullable LivingEntity entity, CopperGolem golem) {
        return entity != null
                && entity != golem
                && entity.isAlive()
                && !entity.isRemoved()
                && entity.level() == golem.level()
                && entity instanceof Enemy;
    }

    private static boolean isTargeting(LivingEntity entity, CopperGolem golem) {
        if (entity instanceof Mob mob && mob.getTarget() == golem) {
            return true;
        }
        if (!entity.getBrain().checkMemory(MemoryModuleType.ATTACK_TARGET, MemoryStatus.REGISTERED)) {
            return false;
        }
        return entity.getBrain().getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null) == golem;
    }
}
