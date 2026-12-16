package dev.bettercoppergolemsorting.state.flee;

import dev.bettercoppergolemsorting.courage.CourageRefreshReason;
import dev.bettercoppergolemsorting.courage.CourageScheduler;
import dev.bettercoppergolemsorting.courage.CourageService;
import dev.bettercoppergolemsorting.courage.CourageTuning;
import dev.bettercoppergolemsorting.state.GolemState;
import dev.bettercoppergolemsorting.state.GolemStateHandler;
import dev.bettercoppergolemsorting.state.GolemStateMachine;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import net.minecraft.world.entity.animal.golem.CopperGolemState;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;

/** Applies the one-per-episode courage penalty and flee buff, then starts the retreat. */
public final class FleeStartState implements GolemStateHandler {
    private static final int SPEED_TICKS = 10 * 20;

    @Override
    public void onEnter(GolemStateMachine machine, ServerLevel level, CopperGolem golem, long gameTime) {
        machine.markFleeStart(gameTime);
        CourageScheduler.onFleeStart(golem, gameTime);
        CourageService.addBaseCourage(golem, -CourageTuning.FLEE_COURAGE_PENALTY);
        golem.addEffect(new MobEffectInstance(MobEffects.SPEED, SPEED_TICKS, 1));
        machine.host().stopAllWork(level, golem, gameTime);
        dropHand(level, golem, EquipmentSlot.MAINHAND);
        dropHand(level, golem, EquipmentSlot.OFFHAND);
        machine.setWeaponSource(null);
        machine.clearCarrying();
        golem.getBrain().eraseMemory(MemoryModuleType.ATTACK_TARGET);
        golem.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
        golem.getBrain().eraseMemory(MemoryModuleType.LOOK_TARGET);
        golem.clearOpenedChestPos();
        golem.setState(CopperGolemState.IDLE);
        machine.markAttackDamageDirty();
        CourageService.refresh(golem, CourageRefreshReason.FLEE_INTERVAL, machine.alertCandidate());
        boolean lowHealth = golem.getHealth() <= golem.getMaxHealth() * 0.25F;
        GolemState next = lowHealth && machine.canPlayDead(gameTime)
                ? GolemState.FLEE_PLAY_DEAD
                : GolemState.FLEE_RETREAT;
        machine.transitionTo(next, level, golem, gameTime);
    }

    private static void dropHand(ServerLevel level, CopperGolem golem, EquipmentSlot slot) {
        ItemStack stack = golem.getItemBySlot(slot).copy();
        if (stack.isEmpty()) {
            return;
        }
        golem.setItemSlot(slot, ItemStack.EMPTY);
        ItemEntity dropped = golem.spawnAtLocation(level, stack);
        if (dropped != null) {
            dropped.setThrower(golem);
            dropped.setPickUpDelay(40);
        }
    }

    @Override
    public void tick(GolemStateMachine machine, ServerLevel level, CopperGolem golem, long gameTime) {}
}
