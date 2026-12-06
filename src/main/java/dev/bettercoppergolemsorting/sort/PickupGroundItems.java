package dev.bettercoppergolemsorting.sort;

import dev.bettercoppergolemsorting.SortingConfig;
import dev.bettercoppergolemsorting.rule.SortingRule;
import java.util.Map;
import java.util.Optional;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.behavior.Behavior;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

/**
 * Last-resort behaviour: while the copper golem has nothing to transport (the transport behaviour
 * writes {@link MemoryModuleType#TRANSPORT_ITEMS_COOLDOWN_TICKS} exactly when it found no target)
 * it walks over to items that have been lying on the ground for a while and picks them up, so the
 * next transport cycle can sort them. It sits at a lower priority than any container work, has a
 * higher one than the vanilla stroll, and never touches the ground while the golem already holds
 * something.
 */
public final class PickupGroundItems extends Behavior<PathfinderMob> {
    /** Same carry limit the golem uses when it takes items out of a chest. */
    private static final int MAX_PICKUP = 16;
    private static final double PICKUP_RANGE_SQR = 2.25D;

    @Nullable
    private ItemEntity target;

    public PickupGroundItems() {
        super(
                Map.of(
                        MemoryModuleType.TRANSPORT_ITEMS_COOLDOWN_TICKS,
                        MemoryStatus.VALUE_PRESENT,
                        MemoryModuleType.WALK_TARGET,
                        MemoryStatus.VALUE_ABSENT));
    }

    @Override
    protected boolean checkExtraStartConditions(ServerLevel level, PathfinderMob body) {
        if (!SortingConfig.enabled() || !SortingConfig.pickupGroundItems()) {
            return false;
        }
        if (!body.getMainHandItem().isEmpty()) {
            return false;
        }
        this.target = findTarget(level, body);
        return this.target != null;
    }

    @Override
    protected boolean canStillUse(ServerLevel level, PathfinderMob body, long gameTime) {
        if (this.target == null || this.target.isRemoved()) {
            return false;
        }
        // A full hand means some other behaviour (or a player) gave us work; stop hoarding.
        return body.getMainHandItem().isEmpty();
    }

    @Override
    protected void tick(ServerLevel level, PathfinderMob body, long gameTime) {
        ItemEntity item = this.target;
        if (item == null) {
            return;
        }
        if (body.distanceToSqr(item) <= PICKUP_RANGE_SQR) {
            pickUp(body, item);
            body.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
            this.target = null;
            return;
        }
        body.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(item, 1.0F, 1));
        body.getLookControl().setLookAt(item);
    }

    @Override
    protected void stop(ServerLevel level, PathfinderMob body, long gameTime) {
        this.target = null;
        body.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
    }

    private static @Nullable ItemEntity findTarget(ServerLevel level, PathfinderMob body) {
        int radius = SortingConfig.groundItemSearchRadius();
        int minAge = SortingConfig.groundItemMinAgeTicks();
        AABB searchArea = new AABB(body.blockPosition()).inflate(radius, Math.min(radius, 8), radius);
        int chunkRadius = Math.floorDiv(radius, 16) + 1;

        ItemEntity best = null;
        double bestDistance = Double.MAX_VALUE;
        for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, searchArea)) {
            if (item.isRemoved() || item.hasPickUpDelay() || item.getAge() < minAge) {
                continue;
            }
            // Do not immediately re-pick an item this golem just abandoned after a failed delivery.
            var thrower = item.getOwner();
            if (thrower != null && body.getUUID().equals(thrower.getUUID())) {
                continue;
            }
            ItemStack stack = item.getItem();
            if (stack.isEmpty()) {
                continue;
            }
            double distance = body.distanceToSqr(item);
            if (distance >= bestDistance) {
                continue;
            }
            if (SortingConfig.groundItemOnlySortable()
                    && !hasDestination(level, body, stack, searchArea, chunkRadius)) {
                continue;
            }
            best = item;
            bestDistance = distance;
        }
        return best;
    }

    private static boolean hasDestination(
            ServerLevel level, PathfinderMob body, ItemStack stack, AABB searchArea, int chunkRadius) {
        Optional<SortingRule> rule = StrategyMatcher.primary(stack);
        return rule.isPresent()
                && TargetFinder.find(level, body, stack, rule.get(), searchArea, chunkRadius).isPresent();
    }

    private static void pickUp(PathfinderMob body, ItemEntity item) {
        ItemStack ground = item.getItem();
        if (ground.isEmpty()) {
            return;
        }
        ItemStack hand = body.getMainHandItem();
        int amount = Math.min(MAX_PICKUP, Math.min(ground.getCount(), ground.getMaxStackSize()));
        if (amount <= 0) {
            return;
        }
        ItemStack newHand;
        if (hand.isEmpty()) {
            newHand = ground.copyWithCount(amount);
        } else {
            if (!ItemStack.isSameItemSameComponents(hand, ground)) {
                return;
            }
            amount = Math.min(amount, hand.getMaxStackSize() - hand.getCount());
            if (amount <= 0) {
                return;
            }
            newHand = hand.copy();
            newHand.grow(amount);
        }
        ground.shrink(amount);
        item.setItem(ground);
        if (ground.isEmpty()) {
            item.discard();
        }
        body.setItemSlot(EquipmentSlot.MAINHAND, newHand);
        body.setGuaranteedDrop(EquipmentSlot.MAINHAND);
    }
}
