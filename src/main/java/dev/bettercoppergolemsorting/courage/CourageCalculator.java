package dev.bettercoppergolemsorting.courage;

import net.minecraft.world.entity.animal.golem.CopperGolem;

/** Pure calculation boundary; it must not scan the world or mutate the golem. */
public interface CourageCalculator {
    CourageResult calculate(CopperGolem golem, CourageData data, long gameTime);
}
