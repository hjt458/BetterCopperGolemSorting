package dev.bettercoppergolemsorting.event;

import dev.bettercoppergolemsorting.courage.CourageService;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

/** Assigns the spawn-time gaussian base courage exactly once per golem. */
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
}
