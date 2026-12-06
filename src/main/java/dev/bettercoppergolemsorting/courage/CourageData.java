package dev.bettercoppergolemsorting.courage;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.util.RandomSource;

/**
 * Per-golem persistent courage data.
 *
 * <p>Only {@code baseCourage} is changed by gameplay in 3b; the two multipliers are individual
 * balance knobs stored with the golem so a future version can tune them without a second data
 * component. Runtime values are deliberately not part of this record.
 */
public record CourageData(float baseCourage, float killGrowth, float threatSensitivity, int version) {
    public static final int CURRENT_VERSION = 1;
    public static final float MIN_BASE = -1.0F;
    public static final float MAX_BASE = 1.0F;
    public static final float INITIAL_MEAN = 0.0F;
    public static final float INITIAL_SIGMA = 0.2F;
    public static final float INITIAL_MIN = -0.5F;
    public static final float INITIAL_MAX = 0.5F;

    public static final CourageData DEFAULT = new CourageData(0.0F, 1.0F, 1.0F, CURRENT_VERSION);

    public static final MapCodec<CourageData> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                    Codec.FLOAT
                            .optionalFieldOf("base_courage", DEFAULT.baseCourage)
                            .forGetter(CourageData::baseCourage),
                    Codec.FLOAT
                            .optionalFieldOf("kill_growth", DEFAULT.killGrowth)
                            .forGetter(CourageData::killGrowth),
                    Codec.FLOAT
                            .optionalFieldOf("threat_sensitivity", DEFAULT.threatSensitivity)
                            .forGetter(CourageData::threatSensitivity),
                    Codec.INT.optionalFieldOf("version", CURRENT_VERSION).forGetter(CourageData::version))
            .apply(instance, CourageData::new));

    public CourageData {
        baseCourage = clamp(baseCourage);
        if (killGrowth <= 0.0F) {
            killGrowth = 1.0F;
        }
        if (threatSensitivity <= 0.0F) {
            threatSensitivity = 1.0F;
        }
        if (version <= 0) {
            version = CURRENT_VERSION;
        }
    }

    public static CourageData initial(RandomSource random) {
        float base = (float) (random.nextGaussian() * INITIAL_SIGMA);
        return new CourageData(clampInitial(base), 1.0F, 1.0F, CURRENT_VERSION);
    }

    public CourageData withBaseCourage(float value) {
        return new CourageData(value, killGrowth, threatSensitivity, version);
    }

    public CourageData addBaseCourage(float delta) {
        return withBaseCourage(baseCourage + delta);
    }

    public static float clamp(float value) {
        return Math.max(MIN_BASE, Math.min(MAX_BASE, value));
    }

    private static float clampInitial(float value) {
        return Math.max(INITIAL_MIN, Math.min(INITIAL_MAX, value));
    }
}
