package dev.bettercoppergolemsorting.state.alert;

import java.util.Comparator;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import net.minecraft.world.entity.monster.Enemy;
import org.jetbrains.annotations.Nullable;

/**
 * Cheap outer watch (32 blocks / 200 ticks) plus the inner alert scan (20 blocks / 20 ticks). Only
 * enemies that can actually path to the golem count; a zombie behind a closed door is ignored.
 */
public final class AlertWatcher {
    public static final double OUTER_RADIUS = 32.0;
    public static final double INNER_RADIUS = 20.0;
    public static final int OUTER_INTERVAL = 200;
    public static final int INNER_INTERVAL = 20;
    private static final int OUTER_PROBE_LIMIT = 2;

    private long nextOuterScan = -1L;
    private @Nullable LivingEntity lastCandidate;

    public @Nullable LivingEntity tickOuter(ServerLevel level, CopperGolem golem, long gameTime) {
        if (nextOuterScan < 0L) {
            nextOuterScan = gameTime + golem.getRandom().nextInt(OUTER_INTERVAL);
        }
        if (gameTime < nextOuterScan) {
            return null;
        }
        nextOuterScan = gameTime + OUTER_INTERVAL;
        this.lastCandidate = findReachable(level, golem, OUTER_RADIUS, OUTER_PROBE_LIMIT, INNER_RADIUS);
        return this.lastCandidate;
    }

    public void clear() {
        this.lastCandidate = null;
    }

    public @Nullable LivingEntity findInner(ServerLevel level, CopperGolem golem) {
        LivingEntity candidate = this.lastCandidate;
        if (candidate != null
                && candidate.isAlive()
                && !candidate.isRemoved()
                && candidate instanceof Enemy
                && candidate.distanceToSqr(golem) <= INNER_RADIUS * INNER_RADIUS) {
            return candidate;
        }
        return findReachable(level, golem, INNER_RADIUS, 1, INNER_RADIUS);
    }

    private static @Nullable LivingEntity findReachable(
            ServerLevel level, CopperGolem golem, double radius, int probeLimit, double acceptRadius) {
        List<LivingEntity> candidates = level.getEntitiesOfClass(
                LivingEntity.class,
                golem.getBoundingBox().inflate(radius),
                entity -> entity != golem
                        && entity.isAlive()
                        && !entity.isRemoved()
                        && entity instanceof Enemy
                        && entity.distanceToSqr(golem) <= acceptRadius * acceptRadius);
        candidates.sort(Comparator.comparingDouble(entity -> entity.distanceToSqr(golem)));
        int probes = 0;
        for (LivingEntity candidate : candidates) {
            if (probes++ >= probeLimit) {
                break;
            }
            if (AlertPathProbe.canReach(level, candidate, golem)) {
                return candidate;
            }
        }
        return null;
    }
}
