package dev.bettercoppergolemsorting.courage;

import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;

/**
 * Per-golem runtime courage model. Collection writes inputs here; the result is computed lazily on
 * the first read and cached until the next collection. The model is never persisted.
 */
public final class CourageModel {
    private CourageInputs inputs;
    private @Nullable LivingEntity candidate;
    private @Nullable CourageResult cached;
    private long collectedAt;
    private long version;

    CourageModel(CourageInputs inputs, @Nullable LivingEntity candidate, long collectedAt) {
        this.inputs = inputs;
        this.candidate = candidate;
        this.collectedAt = collectedAt;
        this.version = 1L;
    }

    public CourageInputs inputs() {
        return inputs;
    }

    public @Nullable LivingEntity candidate() {
        return candidate;
    }

    public long collectedAt() {
        return collectedAt;
    }

    public long version() {
        return version;
    }

    void update(CourageInputs inputs, @Nullable LivingEntity candidate, long collectedAt) {
        this.inputs = inputs;
        this.candidate = candidate;
        this.collectedAt = collectedAt;
        this.cached = null;
        this.version++;
    }

    public CourageResult result(CourageCalculator calculator, long gameTime) {
        if (cached == null) {
            cached = calculator.calculate(inputs, gameTime);
        }
        return cached;
    }

    public void invalidate() {
        cached = null;
    }
}
