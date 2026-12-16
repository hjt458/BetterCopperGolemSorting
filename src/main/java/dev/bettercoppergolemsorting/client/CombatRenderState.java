package dev.bettercoppergolemsorting.client;

import dev.bettercoppergolemsorting.state.GolemState;

/**
 * Synced state machine state copied onto the copper golem render state for the combat pose.
 */
public interface CombatRenderState {
    void bettercoppergolemsorting$setCombatState(GolemState state);

    GolemState bettercoppergolemsorting$getCombatState();
}
