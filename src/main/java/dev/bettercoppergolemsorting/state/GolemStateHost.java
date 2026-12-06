package dev.bettercoppergolemsorting.state;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.animal.golem.CopperGolem;

/**
 * The narrow bridge between the state machine and the actual Brain behaviours.
 *
 * <p>The state machine owns the decision of <em>which</em> state the golem is in; the host owns the
 * vanilla/mod behaviour instances and is the only place that calls their start/tick/stop methods.
 */
public interface GolemStateHost {
    boolean tryStartSorting(ServerLevel level, CopperGolem golem, long gameTime);

    boolean tickSorting(ServerLevel level, CopperGolem golem, long gameTime);

    void stopSorting(ServerLevel level, CopperGolem golem, long gameTime);

    /**
     * Marks the transport's current target as unreachable so a timed-out sort does not retry the same stall.
     */
    default void markSortingTargetUnreachable(CopperGolem golem) {
    }

    boolean tryStartPickup(ServerLevel level, CopperGolem golem, long gameTime);

    boolean tickPickup(ServerLevel level, CopperGolem golem, long gameTime);

    void stopPickup(ServerLevel level, CopperGolem golem, long gameTime);

    default void stopAllWork(ServerLevel level, CopperGolem golem, long gameTime) {
        stopSorting(level, golem, gameTime);
        stopPickup(level, golem, gameTime);
    }
}
