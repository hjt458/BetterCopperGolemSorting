package dev.bettercoppergolemsorting.courage;

/**
 * Immutable result of one courage evaluation.
 *
 * <p>{@code self}, {@code threat} and {@code environment} are the A/B/C terms; they are exposed for
 * the debug command and for tuning. Only {@code combatCourage} is used for decisions.
 */
public record CourageResult(
        float self, float threat, float environment, float combatCourage, CourageStage stage, long evaluatedAt) {
    public CourageResult {
        combatCourage = CourageData.clamp(combatCourage);
        if (stage == null) {
            stage = CourageStage.from(combatCourage);
        }
    }
}
