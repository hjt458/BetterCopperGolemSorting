package dev.bettercoppergolemsorting.mixin;

import com.google.common.collect.ImmutableList;
import com.mojang.datafixers.util.Pair;
import dev.bettercoppergolemsorting.SortingConfig;
import dev.bettercoppergolemsorting.sort.PickupGroundItems;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.entity.ai.ActivityData;
import net.minecraft.world.entity.ai.behavior.BehaviorControl;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import net.minecraft.world.entity.animal.golem.CopperGolemAi;
import net.minecraft.world.entity.schedule.Activity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Slots {@link PickupGroundItems} into the copper golem's IDLE activity at priority 2 — just above
 * the vanilla stroll (which moves to 3), far below the transport behaviour at 0. The behaviour
 * itself only starts while the transport behaviour is cooling down, so sorting always wins.
 */
@Mixin(CopperGolemAi.class)
public abstract class CopperGolemAiMixin {
    @Inject(method = "getActivities", at = @At("RETURN"), cancellable = true)
    private static void bettercoppergolemsorting$addGroundPickup(
            CallbackInfoReturnable<List<ActivityData<CopperGolem>>> cir) {
        if (!SortingConfig.enabled()) {
            return;
        }

        List<ActivityData<CopperGolem>> rebuilt = new ArrayList<>(cir.getReturnValue().size());
        for (ActivityData<CopperGolem> data : cir.getReturnValue()) {
            if (data.activityType() != Activity.IDLE) {
                rebuilt.add(data);
                continue;
            }

            ImmutableList.Builder<Pair<Integer, BehaviorControl<? super CopperGolem>>> pairs = ImmutableList.builder();
            boolean inserted = false;
            for (Pair<Integer, ? extends BehaviorControl<? super CopperGolem>> pair : data.behaviorPriorityPairs()) {
                int priority = pair.getFirst();
                if (!inserted && priority >= 2) {
                    pairs.add(Pair.of(2, new PickupGroundItems()));
                    inserted = true;
                }
                pairs.add(Pair.of(priority >= 2 ? priority + 1 : priority, pair.getSecond()));
            }
            if (!inserted) {
                pairs.add(Pair.of(2, new PickupGroundItems()));
            }

            rebuilt.add(ActivityData.create(
                    data.activityType(), pairs.build(), data.conditions(), data.memoriesToEraseWhenStopped()));
        }
        cir.setReturnValue(rebuilt);
    }
}
