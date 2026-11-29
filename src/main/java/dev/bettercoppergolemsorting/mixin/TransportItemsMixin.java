package dev.bettercoppergolemsorting.mixin;

import dev.bettercoppergolemsorting.SortingConfig;
import dev.bettercoppergolemsorting.rule.Fallback;
import dev.bettercoppergolemsorting.rule.RuleManager;
import dev.bettercoppergolemsorting.rule.SortingRule;
import dev.bettercoppergolemsorting.sort.PlacementEngine;
import dev.bettercoppergolemsorting.sort.ReturnTracker;
import dev.bettercoppergolemsorting.sort.StrategyResolver;
import dev.bettercoppergolemsorting.sort.TargetFinder;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.behavior.TransportItemsBetweenContainers;
import net.minecraft.world.entity.ai.behavior.TransportItemsBetweenContainers.TransportItemTarget;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Replaces the "put the held stack into a nearby chest" half of the copper golem's transport
 * behaviour. Everything that concerns picking items <em>up</em> is left untouched: the golem still
 * loads itself from copper chests exactly like vanilla.
 */
@Mixin(TransportItemsBetweenContainers.class)
public abstract class TransportItemsMixin {
    /** Matches the search radii {@code CopperGolemAi} passes to the behaviour. */
    private static final int SEARCH_HORIZONTAL = 32;
    private static final int SEARCH_VERTICAL = 8;

    @Shadow
    protected abstract void stopTargetingCurrentTarget(PathfinderMob body);

    @Shadow
    protected abstract void clearMemoriesAfterMatchingTargetFound(PathfinderMob body);

    /** Used when every candidate item is on its post-return cooldown, so the golem idles like vanilla. */
    @Invoker("enterCooldownAfterNoMatchingTargetFound")
    protected abstract void bettercoppergolemsorting$enterCooldown(PathfinderMob body);

    /** Chooses the destination container ourselves, instead of "nearest chest that is empty or holds this item". */
    @Inject(method = "getTransportTarget", at = @At("HEAD"), cancellable = true)
    private void bettercoppergolemsorting$findSortingTarget(
            ServerLevel level, PathfinderMob body, CallbackInfoReturnable<Optional<TransportItemTarget>> cir) {
        if (!SortingConfig.enabled() || RuleManager.get().isEmpty()) {
            return;
        }
        ItemStack held = body.getMainHandItem();
        if (held.isEmpty()) {
            return; // picking up from a copper chest: vanilla
        }
        SortingRule rule = RuleManager.get().find(held).orElse(null);
        if (rule == null) {
            if (bettercoppergolemsorting$unmatchedFallsBackToVanilla()) {
                return; // no rule for this item: behave exactly like vanilla
            }
            cir.setReturnValue(Optional.empty());
            return;
        }
        AABB searchArea = bettercoppergolemsorting$searchArea(body);
        int chunkRadius = Math.floorDiv(SEARCH_HORIZONTAL, 16) + 1;
        Optional<TransportItemTarget> found = TargetFinder.find(level, body, held, rule, searchArea, chunkRadius);
        if (found.isEmpty() && rule.fallback() == Fallback.RETURN_TO_SOURCE) {
            BlockPos source = ReturnTracker.sourceFor(body, held);
            Optional<TransportItemTarget> back =
                    TargetFinder.findReturnChest(level, body, held, searchArea, chunkRadius, source);
            if (back.isPresent()) {
                ReturnTracker.markReturning(body, back.get().pos());
            } else {
                ReturnTracker.clearReturning(body);
            }
            cir.setReturnValue(back);
            return;
        }
        ReturnTracker.clearReturning(body);
        cir.setReturnValue(found);
    }

    /** Makes a non-chest container (barrel, hopper, ...) a legal destination. */
    @Inject(method = "isWantedBlock", at = @At("HEAD"), cancellable = true)
    private void bettercoppergolemsorting$wantedBlock(
            PathfinderMob mob, BlockState block, CallbackInfoReturnable<Boolean> cir) {
        if (!SortingConfig.enabled() || RuleManager.get().isEmpty()) {
            return;
        }
        ItemStack held = mob.getMainHandItem();
        if (held.isEmpty()) {
            return; // copper chest as source: vanilla
        }
        if (ReturnTracker.isReturning(mob) && block.is(BlockTags.COPPER_CHESTS)) {
            // Carrying an item back to the chest it came from: that chest is a legal target.
            cir.setReturnValue(true);
            return;
        }
        SortingRule rule = RuleManager.get().find(held).orElse(null);
        if (rule == null) {
            if (bettercoppergolemsorting$unmatchedFallsBackToVanilla()) {
                return;
            }
            cir.setReturnValue(false);
            return;
        }
        // Any block with a block entity can hold a container; our own search only ever yields
        // Containers. What the chest is "for" is decided by its contents, checked on arrival.
        cir.setReturnValue(!block.is(BlockTags.COPPER_CHESTS) && block.hasBlockEntity());
    }

    /** Re-validates the destination at the moment the golem actually drops the item in. */
    @Inject(method = "matchesLeavingItemsRequirement", at = @At("HEAD"), cancellable = true)
    private static void bettercoppergolemsorting$leavingRequirement(
            PathfinderMob body, Container container, CallbackInfoReturnable<Boolean> cir) {
        if (!SortingConfig.enabled() || RuleManager.get().isEmpty()) {
            return;
        }
        ItemStack held = body.getMainHandItem();
        if (held.isEmpty()) {
            return;
        }
        if (ReturnTracker.isReturning(body) && TargetFinder.hasRoom(container, held)) {
            // Returning to the copper chest: accept anything that physically fits.
            cir.setReturnValue(true);
            return;
        }
        SortingRule rule = RuleManager.get().find(held).orElse(null);
        if (rule == null) {
            if (bettercoppergolemsorting$unmatchedFallsBackToVanilla()) {
                return;
            }
            cir.setReturnValue(false);
            return;
        }
        cir.setReturnValue(
                PlacementEngine.canAccept(container, held, rule) && StrategyResolver.accepts(container, held));
    }

    /** merge_first placement, {@code max_per_slot} and the per-rule fallback. */
    @Inject(method = "putDownItem", at = @At("HEAD"), cancellable = true)
    private void bettercoppergolemsorting$putDownItem(PathfinderMob body, Container container, CallbackInfo ci) {
        if (!SortingConfig.enabled() || RuleManager.get().isEmpty()) {
            return;
        }
        ItemStack held = body.getMainHandItem();
        if (held.isEmpty()) {
            return;
        }
        if (ReturnTracker.isReturning(body)) {
            // Carrying the item back to a copper chest: plain drop-off, no rule constraints.
            Item item = held.getItem();
            ItemStack remainder = PlacementEngine.placeLoose(container, held);
            container.setChanged();
            body.setItemSlot(EquipmentSlot.MAINHAND, remainder);
            if (remainder.isEmpty()) {
                ReturnTracker.clearReturning(body);
                ReturnTracker.forgetSource(body);
                ReturnTracker.blockItem(body, item, SortingConfig.returnBlockTicks());
                this.clearMemoriesAfterMatchingTargetFound(body);
            } else {
                this.stopTargetingCurrentTarget(body);
            }
            ci.cancel();
            return;
        }
        SortingRule rule = RuleManager.get().find(held).orElse(null);
        if (rule == null) {
            return;
        }

        ItemStack remainder = PlacementEngine.place(container, held, rule);
        container.setChanged();
        if (!remainder.isEmpty() && rule.fallback() == Fallback.DROP) {
            bettercoppergolemsorting$drop(body, remainder);
            remainder = ItemStack.EMPTY;
        }
        body.setItemSlot(EquipmentSlot.MAINHAND, remainder);

        if (remainder.isEmpty()) {
            this.clearMemoriesAfterMatchingTargetFound(body);
        } else {
            this.stopTargetingCurrentTarget(body);
        }
        ci.cancel();
    }

    /**
     * Vanilla takes the first non-empty slot. We skip items that were just carried back (post-return
     * cooldown) and remember which chest the item came from so it can be returned there later.
     */
    @Inject(method = "pickUpItems", at = @At("HEAD"), cancellable = true)
    private void bettercoppergolemsorting$pickUpItems(PathfinderMob body, Container container, CallbackInfo ci) {
        if (!SortingConfig.enabled() || RuleManager.get().isEmpty()) {
            return;
        }
        ItemStack picked = bettercoppergolemsorting$pickUpAllowed(body, container);
        if (picked.isEmpty()) {
            // Everything in this chest is on its post-return cooldown: idle instead of retrying forever.
            this.bettercoppergolemsorting$enterCooldown(body);
            ci.cancel();
            return;
        }
        body.setItemSlot(EquipmentSlot.MAINHAND, picked);
        body.setGuaranteedDrop(EquipmentSlot.MAINHAND);
        container.setChanged();
        if (container instanceof BlockEntity blockEntity) {
            ReturnTracker.recordSource(body, blockEntity.getBlockPos(), picked);
        }
        this.clearMemoriesAfterMatchingTargetFound(body);
        ci.cancel();
    }

    private static ItemStack bettercoppergolemsorting$pickUpAllowed(PathfinderMob body, Container container) {
        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            ItemStack stack = container.getItem(slot);
            if (stack.isEmpty() || ReturnTracker.isBlocked(body, stack)) {
                continue;
            }
            return container.removeItem(slot, Math.min(stack.getCount(), 16));
        }
        return ItemStack.EMPTY;
    }

    /**
     * Vanilla only ever checks "is there a block above / a cat on top", which is wrong for barrels and
     * every other container that is not a chest.
     */
    @Inject(method = "isTargetBlocked", at = @At("HEAD"), cancellable = true)
    private void bettercoppergolemsorting$targetBlocked(
            Level level, TransportItemTarget target, CallbackInfoReturnable<Boolean> cir) {
        if (!SortingConfig.enabled() || RuleManager.get().isEmpty()) {
            return;
        }
        if (!(target.state().getBlock() instanceof ChestBlock)) {
            cir.setReturnValue(false);
        }
    }

    /** {@code unmatched: drop} — an item no rule knows about is simply released where the golem stands. */
    @Inject(method = "enterCooldownAfterNoMatchingTargetFound", at = @At("HEAD"))
    private void bettercoppergolemsorting$dropUnmatched(PathfinderMob body, CallbackInfo ci) {
        if (!SortingConfig.enabled() || SortingConfig.unmatched() != SortingConfig.UnmatchedMode.DROP) {
            return;
        }
        ItemStack held = body.getMainHandItem();
        if (held.isEmpty() || RuleManager.get().find(held).isPresent()) {
            return;
        }
        ItemStack dropped = held.copy();
        body.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        bettercoppergolemsorting$drop(body, dropped);
    }

    /** {@code unmatched_items = vanilla}: an item no rule knows about keeps the original behaviour. */
    private static boolean bettercoppergolemsorting$unmatchedFallsBackToVanilla() {
        return SortingConfig.unmatched() == SortingConfig.UnmatchedMode.VANILLA;
    }

    private static void bettercoppergolemsorting$drop(PathfinderMob body, ItemStack stack) {
        if (body.level() instanceof ServerLevel serverLevel) {
            body.spawnAtLocation(serverLevel, stack, 0.5F);
        }
    }

    private static AABB bettercoppergolemsorting$searchArea(PathfinderMob body) {
        int horizontal = body.isPassenger() ? 1 : SEARCH_HORIZONTAL;
        int vertical = body.isPassenger() ? 1 : SEARCH_VERTICAL;
        return new AABB(body.blockPosition()).inflate(horizontal, vertical, horizontal);
    }
}
