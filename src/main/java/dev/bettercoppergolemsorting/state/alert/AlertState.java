package dev.bettercoppergolemsorting.state.alert;

import dev.bettercoppergolemsorting.courage.CourageResult;
import dev.bettercoppergolemsorting.courage.CourageService;
import dev.bettercoppergolemsorting.courage.CourageTuning;
import dev.bettercoppergolemsorting.state.GolemState;
import dev.bettercoppergolemsorting.state.GolemStateHandler;
import dev.bettercoppergolemsorting.state.GolemStateMachine;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import org.jetbrains.annotations.Nullable;

/**
 * 3b-2 alert state: stop normal work, re-check reachable enemies every 20 ticks, and return to the
 * state that was interrupted when none remain. Combat/flee branching is deliberately not here yet.
 */
public final class AlertState implements GolemStateHandler {
    private final AlertWatcher watcher = new AlertWatcher();
    private @Nullable GolemState returnState;
    private long nextScan;

    @Override
    public void onEnter(GolemStateMachine machine, ServerLevel level, CopperGolem golem, long gameTime) {
        GolemState previous = machine.previousState();
        returnState = previous == GolemState.IDLE
                || previous == GolemState.SORTING
                || previous == GolemState.PICKUP
                || previous == GolemState.DELIVERING
                ? previous
                : GolemState.IDLE;
        nextScan = gameTime + AlertWatcher.INNER_INTERVAL;
        machine.host().stopAllWork(level, golem, gameTime);
    }

    @Override
    public void tick(GolemStateMachine machine, ServerLevel level, CopperGolem golem, long gameTime) {
        if (gameTime < nextScan) {
            return;
        }
        nextScan = gameTime + AlertWatcher.INNER_INTERVAL;
        LivingEntity candidate = watcher.findInner(level, golem);
        if (candidate == null) {
            machine.transitionTo(returnState == null ? GolemState.IDLE : returnState, level, golem, gameTime);
            return;
        }
        machine.setAlertCandidate(candidate);
        CourageService.refresh(golem, dev.bettercoppergolemsorting.courage.CourageRefreshReason.ALERT, candidate);
        CourageResult courage = CourageService.result(golem, candidate);
        float threshold = machine.previousState() == GolemState.EXIT_FLEE
                ? CourageTuning.COMBAT_REENTER
                : CourageTuning.COMBAT_ENTER;
        machine.transitionTo(
                courage.combatCourage() >= threshold
                        ? GolemState.COMBAT
                        : GolemState.FLEE_START,
                level,
                golem,
                gameTime);
    }

    @Override
    public void onExit(GolemStateMachine machine, ServerLevel level, CopperGolem golem, long gameTime) {
        returnState = null;
        watcher.clear();
    }
}
