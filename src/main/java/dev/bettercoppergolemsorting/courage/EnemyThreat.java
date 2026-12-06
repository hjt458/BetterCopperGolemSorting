package dev.bettercoppergolemsorting.courage;

import net.minecraft.world.entity.LivingEntity;

/** Raw per-enemy facts collected by {@link ThreatScanner}; the formula lives in the calculator. */
public record EnemyThreat(
        LivingEntity entity, double distance, float attackDamage, boolean canReachMe, boolean canHitNow) {}
