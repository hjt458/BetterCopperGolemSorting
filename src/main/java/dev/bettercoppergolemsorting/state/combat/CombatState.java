package dev.bettercoppergolemsorting.state.combat;

import dev.bettercoppergolemsorting.BetterCopperGolemSorting;
import dev.bettercoppergolemsorting.SortingConfig;
import dev.bettercoppergolemsorting.courage.CourageRefreshReason;
import dev.bettercoppergolemsorting.courage.CourageResult;
import dev.bettercoppergolemsorting.courage.CourageScheduler;
import dev.bettercoppergolemsorting.courage.CourageService;
import dev.bettercoppergolemsorting.courage.CourageTuning;
import dev.bettercoppergolemsorting.courage.DefaultCourageCalculator;
import dev.bettercoppergolemsorting.courage.EnemyThreat;
import dev.bettercoppergolemsorting.courage.ThreatScanner;
import dev.bettercoppergolemsorting.courage.ThreatSnapshot;
import dev.bettercoppergolemsorting.sort.TargetFinder;
import dev.bettercoppergolemsorting.state.GolemState;
import dev.bettercoppergolemsorting.state.GolemStateBehavior;
import dev.bettercoppergolemsorting.state.GolemStateHandler;
import dev.bettercoppergolemsorting.state.GolemStateMachine;
import dev.bettercoppergolemsorting.state.alert.AlertPathProbe;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import net.minecraft.world.entity.animal.golem.CopperGolemState;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

/**
 * 3b-4a combat loop: keep one primary target, find and take a melee tool from a nearby chest, fight
 * with it, and return it when the threat is gone. Main-hand non-weapon cargo is dropped at the
 * golem's feet (policy A); it is not restored automatically in this slice.
 */
public final class CombatState implements GolemStateHandler {
    private static final int ATTACK_INTERVAL_TICKS = 20;
    private static final int HIT_DELAY_TICKS = 5;
    private static final double APPROACH_DISTANCE_SQR = 9.0;
    private static final int STRENGTH_TICKS = 20 * 20;
    private static final int TAKE_INTERACTION_TICKS = 20;
    private static final long WEAPON_PHASE_TIMEOUT = 400L;
    private static final double WEAPON_REACH_DISTANCE_SQR = 4.0;

    private enum Phase {
        FIND_WEAPON,
        GO_TO_WEAPON,
        TAKE_WEAPON,
        APPROACH,
        ATTACK,
        RETURN_WEAPON
    }

    private Phase phase = Phase.FIND_WEAPON;
    private long phaseStartedAt;
    private boolean weaponPathChecked;
    private @Nullable BlockPos openedWeaponPos;
    private long pendingHitAt = -1L;
    private int pendingTargetId = -1;

    @Override
    public void onEnter(GolemStateMachine machine, ServerLevel level, CopperGolem golem, long gameTime) {
        machine.host().stopAllWork(level, golem, gameTime);
        golem.getNavigation().stop();
        openedWeaponPos = null;
        pendingHitAt = -1L;
        pendingTargetId = -1;

        LivingEntity target = machine.alertCandidate();
        if (!isValidTarget(golem, target)) {
            target = primaryTarget(machine, level, golem);
        }
        if (target == null) {
            machine.transitionTo(GolemState.IDLE, level, golem, gameTime);
            return;
        }

        golem.addEffect(new MobEffectInstance(MobEffects.STRENGTH, STRENGTH_TICKS, 1));
        machine.setCombatTarget(target);
        machine.setNextAttackTick(gameTime);
        CourageScheduler.onCombatStart(golem, target, gameTime);

        if (machine.weaponSource() != null && !machine.hasBorrowedWeapon(golem)) {
            machine.setWeaponSource(null);
        }

        // Policy A: a non-weapon main-hand stack is cargo from the work episode; drop it rather than
        // letting it block weapon search or be mistaken for a combat weapon.
        if (!golem.getMainHandItem().isEmpty() && !WeaponItems.isWeapon(golem.getMainHandItem())) {
            dropMainHand(level, golem);
            machine.clearCarrying();
        }

        if (WeaponItems.isWeapon(golem.getMainHandItem())) {
            setPhase(Phase.APPROACH, gameTime);
        } else {
            setPhase(Phase.FIND_WEAPON, gameTime);
        }
    }

    @Override
    public void tick(GolemStateMachine machine, ServerLevel level, CopperGolem golem, long gameTime) {
        LivingEntity target = machine.combatTarget();
        if (!isValidTarget(golem, target)) {
            target = primaryTarget(machine, level, golem);
            if (target == null) {
                CourageService.refresh(golem, CourageRefreshReason.PRIMARY_LOST, null);
                startReturnOrIdle(machine, level, golem, gameTime);
                return;
            }
            machine.setCombatTarget(target);
            machine.setAlertCandidate(target);
            machine.setNextAttackTick(gameTime);
            pendingHitAt = -1L;
            pendingTargetId = -1;
            CourageService.refresh(golem, CourageRefreshReason.PRIMARY_LOST, target);
            CourageScheduler.onCombatStart(golem, target, gameTime);
        }

        CourageRefreshReason refresh = CourageScheduler.pollCombat(golem, target, gameTime);
        if (refresh != null) {
            CourageService.refresh(golem, refresh, target);
        }
        CourageResult courage = CourageService.result(golem, target);
        if (machine.ticksInState(gameTime) >= CourageTuning.COMBAT_MIN_ENGAGE_TICKS
                && courage.combatCourage() <= CourageTuning.COMBAT_LEAVE) {
            machine.transitionTo(GolemState.FLEE_START, level, golem, gameTime);
            return;
        }

        switch (phase) {
            case FIND_WEAPON -> tickFindWeapon(machine, level, golem, gameTime);
            case GO_TO_WEAPON -> tickGoToWeapon(machine, level, golem, gameTime);
            case TAKE_WEAPON -> tickTakeWeapon(machine, level, golem, gameTime);
            case APPROACH, ATTACK -> tickFight(machine, level, golem, target, gameTime);
            case RETURN_WEAPON -> tickReturnWeapon(machine, level, golem, gameTime);
        }
    }

    private void tickFindWeapon(
            GolemStateMachine machine, ServerLevel level, CopperGolem golem, long gameTime) {
        if (machine.weaponSource() != null && !machine.hasBorrowedWeapon(golem)) {
            machine.setWeaponSource(null);
        }
        if (!golem.getMainHandItem().isEmpty()) {
            if (WeaponItems.isWeapon(golem.getMainHandItem())) {
                setPhase(Phase.APPROACH, gameTime);
            } else {
                dropMainHand(level, golem);
                machine.clearCarrying();
            }
            return;
        }

        Optional<WeaponSource> found = TargetFinder.findWeaponSource(level, golem);
        if (found.isPresent()) {
            machine.setWeaponSource(found.get());
            setPhase(Phase.GO_TO_WEAPON, gameTime);
        } else {
            // No weapon is not a reason to stop fighting.
            setPhase(Phase.APPROACH, gameTime);
        }
    }

    private void tickGoToWeapon(
            GolemStateMachine machine, ServerLevel level, CopperGolem golem, long gameTime) {
        WeaponSource source = machine.weaponSource();
        if (source == null) {
            setPhase(Phase.FIND_WEAPON, gameTime);
            return;
        }
        BlockPos pos = source.containerPos();
        BlockEntity blockEntity = level.getBlockEntity(pos);
        if (!isUsableContainer(level, blockEntity, pos)) {
            machine.setWeaponSource(null);
            setPhase(Phase.FIND_WEAPON, gameTime);
            return;
        }
        if (!weaponPathChecked) {
            weaponPathChecked = true;
            if (!AlertPathProbe.canReach(level, golem, pos)) {
                markUnreachable(golem, level, pos);
                machine.setWeaponSource(null);
                setPhase(Phase.FIND_WEAPON, gameTime);
                return;
            }
        }

        if (golem.position().distanceToSqr(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D)
                <= WEAPON_REACH_DISTANCE_SQR) {
            golem.getNavigation().stop();
            openWeaponContainer(golem, pos, (Container) blockEntity);
            setPhase(Phase.TAKE_WEAPON, gameTime);
            return;
        }

        if (gameTime - phaseStartedAt > WEAPON_PHASE_TIMEOUT) {
            markUnreachable(golem, level, pos);
            machine.setWeaponSource(null);
            setPhase(Phase.FIND_WEAPON, gameTime);
            return;
        }
        golem.getNavigation().moveTo(pos.getX() + 0.5D, pos.getY(), pos.getZ() + 0.5D, 1.0D);
        golem.getLookControl().setLookAt(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D);
    }

    private void tickTakeWeapon(
            GolemStateMachine machine, ServerLevel level, CopperGolem golem, long gameTime) {
        if (gameTime - phaseStartedAt < TAKE_INTERACTION_TICKS) {
            return;
        }
        WeaponSource source = machine.weaponSource();
        if (source == null) {
            closeWeaponContainer(level, golem);
            setPhase(Phase.FIND_WEAPON, gameTime);
            return;
        }
        BlockEntity blockEntity = level.getBlockEntity(source.containerPos());
        if (!(blockEntity instanceof Container container)) {
            closeWeaponContainer(level, golem);
            machine.setWeaponSource(null);
            setPhase(Phase.FIND_WEAPON, gameTime);
            return;
        }
        int slot = source.slot();
        if (slot < 0 || slot >= container.getContainerSize()) {
            closeWeaponContainer(level, golem);
            machine.setWeaponSource(null);
            setPhase(Phase.FIND_WEAPON, gameTime);
            return;
        }
        ItemStack current = container.getItem(slot);
        if (!WeaponItems.isWeapon(current)) {
            closeWeaponContainer(level, golem);
            machine.setWeaponSource(null);
            setPhase(Phase.FIND_WEAPON, gameTime);
            return;
        }

        ItemStack taken = current.copy();
        container.removeItem(slot, taken.getCount());
        container.setChanged();
        if (!golem.getMainHandItem().isEmpty()) {
            dropMainHand(level, golem);
        }
        golem.setItemSlot(EquipmentSlot.MAINHAND, taken);
        machine.markAttackDamageDirty();
        machine.setWeaponSource(new WeaponSource(source.containerPos(), slot, taken));
        closeWeaponContainer(level, golem);
        golem.setState(CopperGolemState.IDLE);
        setPhase(Phase.APPROACH, gameTime);
        machine.setNextAttackTick(gameTime);
    }

    private void tickFight(
            GolemStateMachine machine,
            ServerLevel level,
            CopperGolem golem,
            LivingEntity target,
            long gameTime) {
        golem.getLookControl().setLookAt(target, 30.0F, 30.0F);
        if (golem.distanceToSqr(target) > APPROACH_DISTANCE_SQR
                || !golem.getSensing().hasLineOfSight(target)) {
            pendingHitAt = -1L;
            pendingTargetId = -1;
            if (phase != Phase.APPROACH) {
                setPhase(Phase.APPROACH, gameTime);
            }
            golem.getNavigation().moveTo(target, 1.0D);
            return;
        }

        golem.getNavigation().stop();
        if (phase != Phase.ATTACK) {
            setPhase(Phase.ATTACK, gameTime);
        }
        if (pendingHitAt >= 0L) {
            if (gameTime >= pendingHitAt) {
                if (pendingTargetId == target.getId()
                        && isValidTarget(golem, target)
                        && golem.distanceToSqr(target) <= APPROACH_DISTANCE_SQR
                        && golem.getSensing().hasLineOfSight(target)) {
                    golem.doHurtTarget(level, target);
                    level.sendParticles(
                            ParticleTypes.CRIT,
                            target.getX(),
                            target.getY(0.6D),
                            target.getZ(),
                            8,
                            0.25D,
                            0.25D,
                            0.25D,
                            0.05D);
                    machine.markAttackDamageDirty();
                }
                pendingHitAt = -1L;
                pendingTargetId = -1;
            }
            return;
        }
        if (gameTime >= machine.nextAttackTick()) {
            golem.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT);
            pendingHitAt = gameTime + HIT_DELAY_TICKS;
            pendingTargetId = target.getId();
            machine.setNextAttackTick(gameTime + ATTACK_INTERVAL_TICKS);
        }
    }

    private void tickReturnWeapon(
            GolemStateMachine machine, ServerLevel level, CopperGolem golem, long gameTime) {
        WeaponSource source = machine.weaponSource();
        if (source == null || !machine.hasBorrowedWeapon(golem)) {
            if (golem.getMainHandItem().isEmpty()) {
                machine.setWeaponSource(null);
            }
            machine.transitionTo(GolemState.IDLE, level, golem, gameTime);
            return;
        }
        BlockPos pos = source.containerPos();
        BlockEntity blockEntity = level.getBlockEntity(pos);
        if (!(blockEntity instanceof Container container) || !isUsableContainer(level, blockEntity, pos)) {
            debug("Combat weapon source at {} is gone; keeping the weapon", pos);
            machine.transitionTo(GolemState.IDLE, level, golem, gameTime);
            return;
        }
        if (!weaponPathChecked) {
            weaponPathChecked = true;
            if (!AlertPathProbe.canReach(level, golem, pos)) {
                debug("Combat weapon source at {} is unreachable; keeping the weapon", pos);
                machine.transitionTo(GolemState.IDLE, level, golem, gameTime);
                return;
            }
        }

        if (golem.position().distanceToSqr(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D)
                > WEAPON_REACH_DISTANCE_SQR) {
            if (gameTime - phaseStartedAt > WEAPON_PHASE_TIMEOUT) {
                debug("Timed out returning combat weapon to {}; keeping the weapon", pos);
                machine.transitionTo(GolemState.IDLE, level, golem, gameTime);
                return;
            }
            golem.getNavigation().moveTo(pos.getX() + 0.5D, pos.getY(), pos.getZ() + 0.5D, 1.0D);
            golem.getLookControl().setLookAt(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D);
            return;
        }

        golem.getNavigation().stop();
        int returnSlot = chooseReturnSlot(container, source.slot());
        if (returnSlot < 0) {
            debug("No room to return combat weapon at {}; keeping the weapon", pos);
            machine.transitionTo(GolemState.IDLE, level, golem, gameTime);
            return;
        }
        container.setItem(returnSlot, golem.getMainHandItem().copy());
        container.setChanged();
        golem.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        machine.markAttackDamageDirty();
        machine.setWeaponSource(null);
        machine.clearCarrying();
        golem.setState(CopperGolemState.IDLE);
        machine.transitionTo(GolemState.IDLE, level, golem, gameTime);
    }

    private void startReturnOrIdle(
            GolemStateMachine machine, ServerLevel level, CopperGolem golem, long gameTime) {
        if (machine.weaponSource() != null && machine.hasBorrowedWeapon(golem)) {
            setPhase(Phase.RETURN_WEAPON, gameTime);
            return;
        }
        machine.setWeaponSource(null);
        machine.transitionTo(GolemState.IDLE, level, golem, gameTime);
    }

    @Override
    public void onExit(GolemStateMachine machine, ServerLevel level, CopperGolem golem, long gameTime) {
        closeWeaponContainer(level, golem);
        golem.getNavigation().stop();
        machine.setCombatTarget(null);
        phase = Phase.FIND_WEAPON;
        weaponPathChecked = false;
        pendingHitAt = -1L;
        pendingTargetId = -1;
    }

    private void openWeaponContainer(CopperGolem golem, BlockPos pos, Container container) {
        container.startOpen(golem);
        golem.setOpenedChestPos(pos);
        openedWeaponPos = pos;
        golem.setState(CopperGolemState.GETTING_ITEM);
        golem.playSound(SoundEvents.COPPER_GOLEM_ITEM_GET);
    }

    private void closeWeaponContainer(ServerLevel level, CopperGolem golem) {
        if (openedWeaponPos != null) {
            BlockEntity blockEntity = level.getBlockEntity(openedWeaponPos);
            if (blockEntity instanceof Container container
                    && container.getEntitiesWithContainerOpen().contains(golem)) {
                container.stopOpen(golem);
            }
            openedWeaponPos = null;
        }
        golem.clearOpenedChestPos();
        golem.setState(CopperGolemState.IDLE);
    }

    private void setPhase(Phase next, long gameTime) {
        if (phase == next) {
            return;
        }
        phase = next;
        phaseStartedAt = gameTime;
        weaponPathChecked = false;
    }

    private static boolean isUsableContainer(ServerLevel level, @Nullable BlockEntity blockEntity, BlockPos pos) {
        return blockEntity instanceof Container
                && !(blockEntity instanceof BaseContainerBlockEntity locked && locked.isLocked())
                && !ChestBlock.isChestBlockedAt(level, pos);
    }

    private static int chooseReturnSlot(Container container, int preferredSlot) {
        if (preferredSlot >= 0
                && preferredSlot < container.getContainerSize()
                && container.getItem(preferredSlot).isEmpty()) {
            return preferredSlot;
        }
        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            if (container.getItem(slot).isEmpty()) {
                return slot;
            }
        }
        return -1;
    }

    private static void markUnreachable(CopperGolem golem, ServerLevel level, BlockPos pos) {
        Set<GlobalPos> unreachable = new HashSet<>(golem.getBrain()
                .getMemory(MemoryModuleType.UNREACHABLE_TRANSPORT_BLOCK_POSITIONS)
                .orElse(Set.of()));
        if (unreachable.add(GlobalPos.of(level.dimension(), pos))) {
            if (unreachable.size() > 50) {
                unreachable.remove(unreachable.iterator().next());
            }
            golem.getBrain().setMemory(MemoryModuleType.UNREACHABLE_TRANSPORT_BLOCK_POSITIONS, unreachable);
        }
    }

    private static void dropMainHand(ServerLevel level, CopperGolem golem) {
        ItemStack stack = golem.getMainHandItem().copy();
        if (stack.isEmpty()) {
            return;
        }
        golem.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        GolemStateBehavior.markAttackDamageDirty(golem);
        ItemEntity dropped = golem.spawnAtLocation(level, stack);
        if (dropped != null) {
            dropped.setThrower(golem);
            dropped.setPickUpDelay(40);
        }
        golem.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
    }

    private static void debug(String message, Object... args) {
        if (SortingConfig.debug()) {
            BetterCopperGolemSorting.LOGGER.info(message, args);
        }
    }

    private static LivingEntity primaryTarget(
            GolemStateMachine machine, ServerLevel level, CopperGolem golem) {
        ThreatSnapshot snapshot = ThreatScanner.scan(level, golem, machine.alertCandidate());
        EnemyThreat primary = snapshot.primary();
        if (primary == null) {
            float sensitivity = CourageService.get(golem).threatSensitivity();
            primary = snapshot.secondary().stream()
                    .max(Comparator.comparingDouble(
                            enemy -> DefaultCourageCalculator.threatValue(enemy, sensitivity)))
                    .orElse(null);
        }
        return primary == null ? null : primary.entity();
    }

    private static boolean isValidTarget(CopperGolem golem, LivingEntity target) {
        return target != null
                && target.isAlive()
                && !target.isRemoved()
                && target.level() == golem.level();
    }
}
