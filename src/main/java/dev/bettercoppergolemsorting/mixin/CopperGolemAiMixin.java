package dev.bettercoppergolemsorting.mixin;

import com.google.common.collect.ImmutableList;
import com.mojang.datafixers.util.Pair;
import dev.bettercoppergolemsorting.SortingConfig;
import dev.bettercoppergolemsorting.sort.PickupGroundItems;
import dev.bettercoppergolemsorting.state.GolemStateBehavior;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.entity.ai.ActivityData;
import net.minecraft.world.entity.ai.behavior.BehaviorControl;
import net.minecraft.world.entity.ai.behavior.TransportItemsBetweenContainers;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import net.minecraft.world.entity.animal.golem.CopperGolemAi;
import net.minecraft.world.entity.schedule.Activity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Replaces the vanilla IDLE transport behaviour and the mod's old pickup insertion with a single
 * {@link GolemStateBehavior}. That behaviour owns a 3a state machine and drives the transport and
 * pickup instances itself, so IDLE/SORTING/PICKUP have one owner instead of three parallel tasks.
 *
 * <p>When the mod is disabled the activity list is returned untouched and the golem is vanilla.
 */
@Mixin(CopperGolemAi.class)
public abstract class CopperGolemAiMixin {
    @Inject(method = "getActivities", at = @At("RETURN"), cancellable = true)
    private static void bettercoppergolemsorting$installStateMachine(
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
            BehaviorControl<? super CopperGolem> stateMachine = new GolemStateBehavior();
            pairs.add(Pair.of(0, stateMachine));

            for (Pair<Integer, ? extends BehaviorControl<? super CopperGolem>> pair : data.behaviorPriorityPairs()) {
                BehaviorControl<? super CopperGolem> behavior = pair.getSecond();
                if (behavior instanceof TransportItemsBetweenContainers || behavior instanceof PickupGroundItems) {
                    continue;
                }
                pairs.add(Pair.of(pair.getFirst(), behavior));
            }

            rebuilt.add(ActivityData.create(
                    data.activityType(), pairs.build(), data.conditions(), data.memoriesToEraseWhenStopped()));
        }
        cir.setReturnValue(rebuilt);
    }
}
