package dev.bettercoppergolemsorting.courage;

/**
 * Presentation/debug label derived from the continuous combat courage. The state machine must use
 * the float value and hysteresis, never this label, for decisions.
 */
public enum CourageStage {
    COLLAPSED("collapsed", -1.0F, -0.75F),
    TIMID("timid", -0.75F, -0.35F),
    STEADY("steady", -0.35F, 0.35F),
    BRAVE("brave", 0.35F, 0.75F),
    FEARLESS("fearless", 0.75F, 1.01F);

    private final String id;
    private final float minInclusive;
    private final float maxExclusive;

    CourageStage(String id, float minInclusive, float maxExclusive) {
        this.id = id;
        this.minInclusive = minInclusive;
        this.maxExclusive = maxExclusive;
    }

    public String id() {
        return id;
    }

    public static CourageStage from(float combatCourage) {
        float value = CourageData.clamp(combatCourage);
        for (CourageStage stage : values()) {
            if (value >= stage.minInclusive && value < stage.maxExclusive) {
                return stage;
            }
        }
        return value < 0.0F ? COLLAPSED : FEARLESS;
    }
}
