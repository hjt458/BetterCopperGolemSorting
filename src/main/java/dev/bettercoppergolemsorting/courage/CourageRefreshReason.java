package dev.bettercoppergolemsorting.courage;

/** The only entry points that are allowed to re-collect a golem's courage inputs. */
public enum CourageRefreshReason {
    ALERT,
    FLEE_INTERVAL,
    HALF_HEALTH,
    PRIMARY_FINISHABLE,
    PRIMARY_LOST,
    DEBUG
}
