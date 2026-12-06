package dev.bettercoppergolemsorting.state;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.animal.golem.CopperGolem;

/**
 * A state that exists in the vocabulary but has no 3a implementation yet. It stops all normal work
 * on entry so a debug transition cannot leave a sorting behaviour running underneath it.
 */
public final class PlaceholderState implements GolemStateHandler {
    @Override
    public void onEnter(GolemStateMachine machine, ServerLevel level, CopperGolem golem, long gameTime) {
        machine.host().stopAllWork(level, golem, gameTime);
    }

    @Override
    public void tick(GolemStateMachine machine, ServerLevel level, CopperGolem golem, long gameTime) {
        // Reserved for 3b.
    }
}
