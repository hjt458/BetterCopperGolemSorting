package dev.bettercoppergolemsorting.event;

import dev.bettercoppergolemsorting.courage.CourageService;
import dev.bettercoppergolemsorting.courage.CourageTuning;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import net.minecraft.world.entity.monster.Enemy;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;

/** Brave persistence hooks: spawn assignment, kill growth and runtime cleanup. */
public final class CourageEvents {
    private CourageEvents() {}

    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide()) {
            return;
        }
        if (event.getEntity() instanceof CopperGolem golem) {
            CourageService.initializeIfMissing(golem, golem.getRandom());
        }
    }

    public static void onEntityLeave(EntityLeaveLevelEvent event) {
        if (!event.getLevel().isClientSide() && event.getEntity() instanceof CopperGolem golem) {
            CourageService.clear(golem);
        }
    }

    public static void onLivingDeath(LivingDeathEvent event) {
        if (event.getEntity().level().isClientSide()) {
            return;
        }
        if (!(event.getSource().getEntity() instanceof CopperGolem golem)) {
            return;
        }
        LivingEntity victim = event.getEntity();
        if (!(victim instanceof Enemy) && victim.getType().getCategory() != MobCategory.MONSTER) {
            return;
        }
        float weight = 1.0F;
        if (victim instanceof Enemy && victim.getMaxHealth() >= 100.0F) {
            weight = 2.0F;
        }
        CourageService.addKillGrowth(golem, weight, CourageTuning.KILL_GROWTH_PER_KILL);
    }
}
