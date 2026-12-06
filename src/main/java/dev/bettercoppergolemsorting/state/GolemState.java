package dev.bettercoppergolemsorting.state;

/**
 * The server-side high-level state of a copper golem.
 *
 * <p>3a only drives {@link #IDLE}, {@link #SORTING}, {@link #PICKUP}, {@link #DELIVERING} and {@link #ALERT}. The
 * combat states are declared now so the state machine, commands and later 3b work agree on the
 * vocabulary, but no 3a code transitions into them yet.
 */
public enum GolemState {
    /** No work; vanilla look-around / short stroll behaviours may run. */
    IDLE,
    /** Carrying items between containers, including the vanilla chest interaction. */
    SORTING,
    /** Picking up a ground item. Lower priority than sorting and never pre-empts it. */
    PICKUP,
    /** Carrying an item that has to reach a container before the work episode ends. */
    DELIVERING,
    /** A hostile candidate has been detected; 3a only reserves the state. */
    ALERT,
    /** Reserved for 3b. */
    COMBAT,
    /** Reserved for 3b. */
    FLEE_START,
    /** Reserved for 3b. */
    FLEE_RETREAT,
    /** Reserved for 3b. */
    FLEE_PLAY_DEAD,
    /** Reserved for 3b. */
    EXIT_FLEE
}
