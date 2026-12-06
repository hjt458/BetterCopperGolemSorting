package dev.bettercoppergolemsorting.state;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.animal.golem.CopperGolem;

/** One state's enter/tick/exit behaviour. Handlers must not hold per-golem mutable state. */
public interface GolemStateHandler {
    default void onEnter(GolemStateMachine machine, ServerLevel level, CopperGolem golem, long gameTime) {}

    void tick(GolemStateMachine machine, ServerLevel level, CopperGolem golem, long gameTime);

    default void onExit(GolemStateMachine machine, ServerLevel level, CopperGolem golem, long gameTime) {}
}
