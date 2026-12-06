package dev.bettercoppergolemsorting.state.flee;

import dev.bettercoppergolemsorting.courage.CourageService;
import dev.bettercoppergolemsorting.courage.CourageTuning;
import dev.bettercoppergolemsorting.state.GolemState;
import dev.bettercoppergolemsorting.state.GolemStateHandler;
import dev.bettercoppergolemsorting.state.GolemStateMachine;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.animal.golem.CopperGolem;

/** Applies the one-per-episode courage penalty and flee buff, then starts the retreat. */
public final class FleeStartState implements GolemStateHandler {
    private static final int SPEED_TICKS = 10 * 20;

    @Override
    public void onEnter(GolemStateMachine machine, ServerLevel level, CopperGolem golem, long gameTime) {
        CourageService.addBaseCourage(golem, -CourageTuning.FLEE_COURAGE_PENALTY);
        golem.addEffect(new MobEffectInstance(MobEffects.SPEED, SPEED_TICKS, 1));
        machine.host().stopAllWork(level, golem, gameTime);
        machine.transitionTo(GolemState.FLEE_RETREAT, level, golem, gameTime);
    }

    @Override
    public void tick(GolemStateMachine machine, ServerLevel level, CopperGolem golem, long gameTime) {}
}
