package dev.bettercoppergolemsorting.courage;

/** Balance constants for the courage model. Keep these together so a datapack/config layer can replace them later. */
public final class CourageTuning {
    public static final float HEALTH_WEIGHT = 0.25F;
    public static final float LOW_HEALTH_PENALTY = 0.40F;
    public static final float BASE_DAMAGE = 1.0F;
    public static final float DAMAGE_SCALE = 4.0F;
    public static final float DAMAGE_WEIGHT = 0.35F;

    public static final float DAMAGE_THREAT_SCALE = 4.0F;
    public static final float DAMAGE_THREAT_WEIGHT = 0.60F;
    public static final float CAN_REACH_PENALTY = 0.30F;
    public static final float CAN_HIT_PENALTY = 0.25F;
    public static final float SECONDARY_WEIGHT = 0.55F;
    public static final float FINISH_HITS = 3.0F;
    public static final float FINISH_RELIEF = 0.50F;

    public static final float ALLY_MAX_BONUS = 0.10F;
    public static final float ALLY_GOLEM_BONUS = 0.02F;
    public static final float ALLY_PLAYER_BONUS = 0.04F;
    public static final float ALLY_PET_BONUS = 0.02F;
    public static final float ENVIRONMENT_CLAMP = 0.20F;

    public static final float KILL_GROWTH_PER_KILL = 0.08F;
    public static final float FLEE_COURAGE_PENALTY = 0.04F;

    public static final float COMBAT_ENTER = -0.55F;
    public static final float COMBAT_LEAVE = -0.70F;
    public static final float COMBAT_REENTER = -0.45F;
    public static final int COMBAT_MIN_ENGAGE_TICKS = 60;
    public static final int FLEE_MIN_TICKS = 100;
    public static final int FLEE_MAX_TICKS = 400;
    public static final int PLAY_DEAD_TICKS = 100;
    public static final int PLAY_DEAD_RETREAT_TICKS = 60;
    public static final int PLAY_DEAD_COOLDOWN_TICKS = 200;
    public static final int RETREAT_RETRY_LIMIT = 3;

    private CourageTuning() {}
}
