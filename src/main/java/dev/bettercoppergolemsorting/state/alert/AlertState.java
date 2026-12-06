package dev.bettercoppergolemsorting.state.alert;

import dev.bettercoppergolemsorting.state.GolemStateHandler;
import dev.bettercoppergolemsorting.state.GolemStateMachine;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.animal.golem.CopperGolem;

/**
 * 3a alert shell: entering it stops sorting/pickup, but detection and the branch to combat/flee are
 * 3b work. No 3a code transitions into this state.
 */
public final class AlertState implements GolemStateHandler {
    @Override
    public void onEnter(GolemStateMachine machine, ServerLevel level, CopperGolem golem, long gameTime) {
        machine.host().stopAllWork(level, golem, gameTime);
    }

    @Override
    public void tick(GolemStateMachine machine, ServerLevel level, CopperGolem golem, long gameTime) {
        // Reserved for 3b: watch the candidate, leave when it disappears or becomes unreachable.
    }
}
