package dev.bettercoppergolemsorting.courage;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;

/**
 * Environment-only C term: dimension/biome, weather, time and nearby allies. It does not read
 * enemies and never changes state; the calculator combines it with A and B.
 */
public final class EnvironmentCourage {
    private static final double ALLY_RADIUS = 16.0;

    private EnvironmentCourage() {}

    public static float collect(ServerLevel level, CopperGolem golem) {
        float environment = dimensionBase(level);
        if (environment == 0.0F) {
            environment = biomeValue(level, golem.blockPosition());
        }
        environment += weatherValue(level, golem.blockPosition());
        environment += timeValue(level);
        environment += allyBonus(level, golem);
        return Math.max(-CourageTuning.ENVIRONMENT_CLAMP, Math.min(CourageTuning.ENVIRONMENT_CLAMP, environment));
    }

    private static float dimensionBase(ServerLevel level) {
        if (level.dimension() == Level.NETHER) {
            return -0.10F;
        }
        if (level.dimension() == Level.END) {
            return -0.08F;
        }
        return 0.0F;
    }

    private static float biomeValue(ServerLevel level, BlockPos pos) {
        Holder<Biome> biome = level.getBiome(pos);
        if (biome.is(Biomes.LUSH_CAVES) || biome.is(Biomes.DRIPSTONE_CAVES) || biome.is(Biomes.DEEP_DARK)) {
            return -0.08F;
        }
        if (biome.is(Biomes.FOREST)
                || biome.is(Biomes.BIRCH_FOREST)
                || biome.is(Biomes.DARK_FOREST)
                || biome.is(Biomes.OLD_GROWTH_BIRCH_FOREST)
                || biome.is(Biomes.TAIGA)
                || biome.is(Biomes.OLD_GROWTH_PINE_TAIGA)
                || biome.is(Biomes.OLD_GROWTH_SPRUCE_TAIGA)
                || biome.is(Biomes.JUNGLE)
                || biome.is(Biomes.SPARSE_JUNGLE)
                || biome.is(Biomes.BAMBOO_JUNGLE)) {
            return 0.04F;
        }
        if (biome.is(Biomes.PLAINS) || biome.is(Biomes.SUNFLOWER_PLAINS)) {
            return 0.02F;
        }
        if (biome.is(Biomes.DESERT) || biome.is(Biomes.BADLANDS) || biome.is(Biomes.ERODED_BADLANDS)
                || biome.is(Biomes.WOODED_BADLANDS)) {
            return -0.05F;
        }
        if (biome.is(Biomes.SWAMP) || biome.is(Biomes.MANGROVE_SWAMP)) {
            return -0.03F;
        }
        if (biome.is(Biomes.OCEAN) || biome.is(Biomes.DEEP_OCEAN)
                || biome.is(Biomes.WARM_OCEAN) || biome.is(Biomes.LUKEWARM_OCEAN)
                || biome.is(Biomes.COLD_OCEAN) || biome.is(Biomes.DEEP_COLD_OCEAN)
                || biome.is(Biomes.DEEP_LUKEWARM_OCEAN)
                || biome.is(Biomes.FROZEN_OCEAN) || biome.is(Biomes.DEEP_FROZEN_OCEAN)
                || biome.is(Biomes.BEACH) || biome.is(Biomes.SNOWY_BEACH)
                || biome.is(Biomes.STONY_SHORE) || biome.is(Biomes.RIVER) || biome.is(Biomes.FROZEN_RIVER)) {
            return -0.05F;
        }
        return 0.0F;
    }

    private static float weatherValue(ServerLevel level, BlockPos pos) {
        if (level.isThundering()) {
            return -0.08F;
        }
        if (level.isRainingAt(pos)) {
            return -0.04F;
        }
        return 0.0F;
    }

    private static float timeValue(ServerLevel level) {
        if (level.dimension() == Level.NETHER || level.dimension() == Level.END) {
            return 0.0F;
        }
        long time = Math.floorMod(level.getGameTime(), 24000L);
        if (time >= 1000L && time < 12000L) {
            return 0.02F;
        }
        if (time >= 13000L && time < 23000L) {
            return -0.06F;
        }
        return 0.0F;
    }

    private static float allyBonus(ServerLevel level, CopperGolem golem) {
        int golems = 0;
        int players = 0;
        int pets = 0;
        for (LivingEntity ally : level.getEntitiesOfClass(
                LivingEntity.class,
                golem.getBoundingBox().inflate(ALLY_RADIUS),
                entity -> entity != golem && entity.isAlive() && !entity.isSpectator())) {
            if (!golem.hasLineOfSight(ally)) {
                continue;
            }
            if (ally instanceof CopperGolem) {
                golems++;
            } else if (ally instanceof Player) {
                players++;
            } else if (ally instanceof TamableAnimal && ally instanceof OwnableEntity ownable
                    && ownable.getOwner() instanceof Player) {
                pets++;
            }
        }
        float bonus = golems * CourageTuning.ALLY_GOLEM_BONUS
                + players * CourageTuning.ALLY_PLAYER_BONUS
                + pets * CourageTuning.ALLY_PET_BONUS;
        return Math.min(CourageTuning.ALLY_MAX_BONUS, bonus);
    }
}
