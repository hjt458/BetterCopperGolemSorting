package dev.bettercoppergolemsorting.courage;

/** Pure calculation boundary; it must not scan the world or mutate the golem. */
public interface CourageCalculator {
    CourageResult calculate(CourageInputs inputs, long gameTime);
}
