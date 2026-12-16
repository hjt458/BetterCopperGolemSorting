package dev.bettercoppergolemsorting.courage;

import dev.bettercoppergolemsorting.state.GolemStateBehavior;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import org.jetbrains.annotations.Nullable;

/**
 * Decides when combat/flee courage must be refreshed. Combat only refreshes on the five planned
 * triggers; flee refreshes every 400 ticks (and once when the penalty is applied).
 */
public final class CourageScheduler {
    private static final int FLEE_REFRESH_INTERVAL = 400;
    private static final Map<UUID, Tracker> TRACKERS = new ConcurrentHashMap<>();

    private CourageScheduler() {}

    private static final class Tracker {
        long nextFleeRefresh = -1L;
        boolean halfHealthArmed = true;
        boolean finishableArmed = true;
        int lastPrimaryId = -1;
    }

    public static void onCombatStart(CopperGolem golem, @Nullable LivingEntity primary, long gameTime) {
        Tracker tracker = TRACKERS.computeIfAbsent(golem.getUUID(), id -> new Tracker());
        int primaryId = primary == null ? -1 : primary.getId();
        if (primaryId != tracker.lastPrimaryId) {
            tracker.finishableArmed = true;
            tracker.lastPrimaryId = primaryId;
        }
        float health = golem.getHealth() / Math.max(1.0F, golem.getMaxHealth());
        tracker.halfHealthArmed = health > 0.5F;
        if (primary != null) {
            float threshold = GolemStateBehavior.attackDamage(golem) * CourageTuning.FINISH_HITS;
            if (primary.getHealth() <= threshold) {
                tracker.finishableArmed = false;
            }
        }
    }

    public static void onFleeStart(CopperGolem golem, long gameTime) {
        Tracker tracker = TRACKERS.computeIfAbsent(golem.getUUID(), id -> new Tracker());
        tracker.nextFleeRefresh = gameTime + FLEE_REFRESH_INTERVAL;
    }

    public static void clear(CopperGolem golem) {
        TRACKERS.remove(golem.getUUID());
    }

    public static @Nullable CourageRefreshReason pollCombat(
            CopperGolem golem, @Nullable LivingEntity target, long gameTime) {
        if (target == null) {
            return null;
        }
        Tracker tracker = TRACKERS.computeIfAbsent(golem.getUUID(), id -> new Tracker());
        float health = golem.getHealth() / Math.max(1.0F, golem.getMaxHealth());
        if (health > 0.55F) {
            tracker.halfHealthArmed = true;
        } else if (health <= 0.5F && tracker.halfHealthArmed) {
            tracker.halfHealthArmed = false;
            return CourageRefreshReason.HALF_HEALTH;
        }

        float threshold = GolemStateBehavior.attackDamage(golem) * CourageTuning.FINISH_HITS;
        if (target.getHealth() > threshold) {
            tracker.finishableArmed = true;
        } else if (tracker.finishableArmed) {
            tracker.finishableArmed = false;
            return CourageRefreshReason.PRIMARY_FINISHABLE;
        }
        return null;
    }

    public static @Nullable CourageRefreshReason pollFlee(CopperGolem golem, long gameTime) {
        Tracker tracker = TRACKERS.computeIfAbsent(golem.getUUID(), id -> new Tracker());
        if (tracker.nextFleeRefresh < 0L) {
            tracker.nextFleeRefresh = gameTime + FLEE_REFRESH_INTERVAL;
        }
        if (gameTime >= tracker.nextFleeRefresh) {
            tracker.nextFleeRefresh = gameTime + FLEE_REFRESH_INTERVAL;
            return CourageRefreshReason.FLEE_INTERVAL;
        }
        return null;
    }
}
