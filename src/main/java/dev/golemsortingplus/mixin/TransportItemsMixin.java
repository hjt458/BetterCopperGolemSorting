package dev.golemsortingplus.mixin;

import dev.golemsortingplus.SortingConfig;
import dev.golemsortingplus.rule.Fallback;
import dev.golemsortingplus.rule.RuleManager;
import dev.golemsortingplus.rule.SortingRule;
import dev.golemsortingplus.sort.PlacementEngine;
import dev.golemsortingplus.sort.TargetFinder;
import java.util.Optional;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.behavior.TransportItemsBetweenContainers;
import net.minecraft.world.entity.ai.behavior.TransportItemsBetweenContainers.TransportItemTarget;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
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

    /** Chooses the destination container ourselves, instead of "nearest chest that is empty or holds this item". */
    @Inject(method = "getTransportTarget", at = @At("HEAD"), cancellable = true)
    private void golemsortingplus$findSortingTarget(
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
            if (golemsortingplus$unmatchedFallsBackToVanilla()) {
                return; // no rule for this item: behave exactly like vanilla
            }
            cir.setReturnValue(Optional.empty());
            return;
        }
        AABB searchArea = golemsortingplus$searchArea(body);
        int chunkRadius = Math.floorDiv(SEARCH_HORIZONTAL, 16) + 1;
        cir.setReturnValue(TargetFinder.find(level, body, held, rule, searchArea, chunkRadius));
    }

    /** Makes a non-chest container (barrel, hopper, ...) a legal destination. */
    @Inject(method = "isWantedBlock", at = @At("HEAD"), cancellable = true)
    private void golemsortingplus$wantedBlock(
            PathfinderMob mob, BlockState block, CallbackInfoReturnable<Boolean> cir) {
        if (!SortingConfig.enabled() || RuleManager.get().isEmpty()) {
            return;
        }
        ItemStack held = mob.getMainHandItem();
        if (held.isEmpty()) {
            return; // copper chest as source: vanilla
        }
        SortingRule rule = RuleManager.get().find(held).orElse(null);
        if (rule == null) {
            if (golemsortingplus$unmatchedFallsBackToVanilla()) {
                return;
            }
            cir.setReturnValue(false);
            return;
        }
        cir.setReturnValue(rule.matchesBlock(block) || TargetFinder.isBackupChest(block));
    }

    /** Re-validates the destination at the moment the golem actually drops the item in. */
    @Inject(method = "matchesLeavingItemsRequirement", at = @At("HEAD"), cancellable = true)
    private static void golemsortingplus$leavingRequirement(
            PathfinderMob body, Container container, CallbackInfoReturnable<Boolean> cir) {
        if (!SortingConfig.enabled() || RuleManager.get().isEmpty()) {
            return;
        }
        ItemStack held = body.getMainHandItem();
        if (held.isEmpty()) {
            return;
        }
        SortingRule rule = RuleManager.get().find(held).orElse(null);
        if (rule == null) {
            if (golemsortingplus$unmatchedFallsBackToVanilla()) {
                return;
            }
            cir.setReturnValue(false);
            return;
        }
        cir.setReturnValue(
                PlacementEngine.canAccept(container, held, rule) && PlacementEngine.contentsMatchRule(container, rule));
    }

    /** merge_first placement, {@code max_per_slot} and the per-rule fallback. */
    @Inject(method = "putDownItem", at = @At("HEAD"), cancellable = true)
    private void golemsortingplus$putDownItem(PathfinderMob body, Container container, CallbackInfo ci) {
        if (!SortingConfig.enabled() || RuleManager.get().isEmpty()) {
            return;
        }
        ItemStack held = body.getMainHandItem();
        if (held.isEmpty()) {
            return;
        }
        SortingRule rule = RuleManager.get().find(held).orElse(null);
        if (rule == null) {
            return;
        }

        ItemStack remainder = PlacementEngine.place(container, held, rule);
        container.setChanged();
        if (!remainder.isEmpty() && rule.fallback() == Fallback.DROP) {
            golemsortingplus$drop(body, remainder);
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
     * Vanilla only ever checks "is there a block above / a cat on top", which is wrong for barrels and
     * every other container that is not a chest.
     */
    @Inject(method = "isTargetBlocked", at = @At("HEAD"), cancellable = true)
    private void golemsortingplus$targetBlocked(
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
    private void golemsortingplus$dropUnmatched(PathfinderMob body, CallbackInfo ci) {
        if (!SortingConfig.enabled() || SortingConfig.unmatched() != SortingConfig.UnmatchedMode.DROP) {
            return;
        }
        ItemStack held = body.getMainHandItem();
        if (held.isEmpty() || RuleManager.get().find(held).isPresent()) {
            return;
        }
        ItemStack dropped = held.copy();
        body.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        golemsortingplus$drop(body, dropped);
    }

    /** {@code unmatched_items = vanilla}: an item no rule knows about keeps the original behaviour. */
    private static boolean golemsortingplus$unmatchedFallsBackToVanilla() {
        return SortingConfig.unmatched() == SortingConfig.UnmatchedMode.VANILLA;
    }

    private static void golemsortingplus$drop(PathfinderMob body, ItemStack stack) {
        if (body.level() instanceof ServerLevel serverLevel) {
            body.spawnAtLocation(serverLevel, stack, 0.5F);
        }
    }

    private static AABB golemsortingplus$searchArea(PathfinderMob body) {
        int horizontal = body.isPassenger() ? 1 : SEARCH_HORIZONTAL;
        int vertical = body.isPassenger() ? 1 : SEARCH_VERTICAL;
        return new AABB(body.blockPosition()).inflate(horizontal, vertical, horizontal);
    }
}
