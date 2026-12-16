package dev.bettercoppergolemsorting.state;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.Container;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.behavior.Behavior;
import net.minecraft.world.entity.ai.behavior.Behavior.Status;
import net.minecraft.world.entity.ai.behavior.TransportItemsBetweenContainers;
import net.minecraft.world.entity.ai.behavior.TransportItemsBetweenContainers.ContainerInteractionState;
import net.minecraft.world.entity.ai.behavior.TransportItemsBetweenContainers.OnTargetReachedInteraction;
import net.minecraft.world.entity.ai.behavior.TransportItemsBetweenContainers.TransportItemTarget;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import net.minecraft.world.entity.animal.golem.CopperGolemState;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import org.jetbrains.annotations.Nullable;
import dev.bettercoppergolemsorting.sort.PickupGroundItems;
import dev.bettercoppergolemsorting.state.alert.AlertWatcher;

/**
 * One Brain behaviour that owns the 3a state machine. The vanilla transport and the mod's ground
 * pickup are deliberately <em>not</em> registered in the IDLE activity any more: they are driven
 * manually by this behaviour, so the state machine is the only place that decides which one runs.
 */
public final class GolemStateBehavior extends Behavior<CopperGolem> implements GolemStateHost {
    private static final int TRANSPORT_HORIZONTAL_SEARCH = 32;
    private static final int TRANSPORT_VERTICAL_SEARCH = 8;

    private static final Map<UUID, GolemStateMachine> ACTIVE_MACHINES = new ConcurrentHashMap<>();

    private static final Map<MemoryModuleType<?>, MemoryStatus> REQUIRED_MEMORIES = Map.of(
            MemoryModuleType.VISITED_BLOCK_POSITIONS,
            MemoryStatus.REGISTERED,
            MemoryModuleType.UNREACHABLE_TRANSPORT_BLOCK_POSITIONS,
            MemoryStatus.REGISTERED,
            MemoryModuleType.ATTACK_TARGET,
            MemoryStatus.REGISTERED);

    private final GolemStateMachine machine;
    private final AlertWatcher alertWatcher = new AlertWatcher();
    private final TransportItemsBetweenContainers sorting;
    private final PickupGroundItems pickup;

    public GolemStateBehavior() {
        super(REQUIRED_MEMORIES);
        this.machine = new GolemStateMachine(this);
        this.sorting = createSortingBehavior();
        this.pickup = new PickupGroundItems();
    }

    @Override
    protected boolean canStillUse(ServerLevel level, CopperGolem golem, long gameTime) {
        return true;
    }

    @Override
    protected boolean timedOut(long gameTime) {
        return false;
    }

    @Override
    protected void start(ServerLevel level, CopperGolem golem, long gameTime) {
        if (dev.bettercoppergolemsorting.SortingConfig.debug()) {
            dev.bettercoppergolemsorting.BetterCopperGolemSorting.LOGGER.info(
                    "Golem {} state behavior start", golem.getUUID());
        }
        ACTIVE_MACHINES.put(golem.getUUID(), this.machine);
        this.machine.start(level, golem, gameTime);
    }

    @Override
    protected void tick(ServerLevel level, CopperGolem golem, long gameTime) {
        this.machine.tick(level, golem, gameTime);
        if (!isNormalWork(this.machine.state())) {
            return;
        }
        if (wasHurtByEnemy(golem)) {
            this.machine.transitionTo(GolemState.ALERT, level, golem, gameTime);
            return;
        }
        if (this.alertWatcher.tickOuter(level, golem, gameTime) != null) {
            this.machine.transitionTo(GolemState.ALERT, level, golem, gameTime);
        }
    }

    private static boolean wasHurtByEnemy(CopperGolem golem) {
        LivingEntity attacker = golem.getLastHurtByMob();
        return attacker instanceof Enemy
                && attacker.isAlive()
                && golem.tickCount - golem.getLastHurtByMobTimestamp() <= 20;
    }

    private static boolean isNormalWork(GolemState state) {
        return state == GolemState.IDLE
                || state == GolemState.SORTING
                || state == GolemState.PICKUP
                || state == GolemState.DELIVERING;
    }

    @Override
    protected void stop(ServerLevel level, CopperGolem golem, long gameTime) {
        ACTIVE_MACHINES.remove(golem.getUUID(), this.machine);
        this.machine.stop(level, golem, gameTime);
    }

    /** Used by the interaction event to protect a golem that is currently fighting or fleeing. */
    public static @Nullable GolemState activeState(CopperGolem golem) {
        GolemStateMachine machine = ACTIVE_MACHINES.get(golem.getUUID());
        return machine == null ? null : machine.state();
    }

    /** Effective attack damage through the state machine's cache, or the vanilla attribute outside it. */
    public static float attackDamage(CopperGolem golem) {
        GolemStateMachine machine = ACTIVE_MACHINES.get(golem.getUUID());
        if (machine != null) {
            return machine.attackDamage(golem);
        }
        var attribute = golem.getAttribute(
                net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE);
        return attribute == null ? 1.0F : (float) attribute.getValue();
    }

    public static void markAttackDamageDirty(CopperGolem golem) {
        GolemStateMachine machine = ACTIVE_MACHINES.get(golem.getUUID());
        if (machine != null) {
            machine.markAttackDamageDirty();
        }
    }

    public static boolean isCombatLocked(CopperGolem golem) {
        GolemStateMachine machine = ACTIVE_MACHINES.get(golem.getUUID());
        if (machine == null) {
            return false;
        }
        GolemState state = machine.state();
        return state == GolemState.ALERT
                || state == GolemState.COMBAT
                || state == GolemState.FLEE_START
                || state == GolemState.FLEE_RETREAT
                || state == GolemState.FLEE_PLAY_DEAD
                || state == GolemState.EXIT_FLEE
                || machine.hasBorrowedWeapon(golem);
    }

    @Override
    public boolean tryStartSorting(ServerLevel level, CopperGolem golem, long gameTime) {
        if (this.sorting.getStatus() == Status.RUNNING) {
            return true;
        }
        // The Brain normally checks this entry condition; manual driving must do it explicitly.
        if (golem.getBrain().hasMemoryValue(MemoryModuleType.TRANSPORT_ITEMS_COOLDOWN_TICKS)) {
            return false;
        }
        return this.sorting.tryStart(level, golem, gameTime);
    }

    @Override
    public boolean tickSorting(ServerLevel level, CopperGolem golem, long gameTime) {
        if (this.sorting.getStatus() != Status.RUNNING) {
            return false;
        }
        this.sorting.tickOrStop(level, golem, gameTime);
        return this.sorting.getStatus() == Status.RUNNING;
    }

    @Override
    public void stopSorting(ServerLevel level, CopperGolem golem, long gameTime) {
        if (this.sorting.getStatus() == Status.RUNNING) {
            this.sorting.doStop(level, golem, gameTime);
        }
        // A failed transport can leave a walk target behind; PICKUP requires WALK_TARGET to be absent.
        golem.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
    }

    @Override
    public void markSortingTargetUnreachable(CopperGolem golem) {
        BlockPos target = ((GolemSortingTransportAccess) this.sorting).golemsortingplus$currentTarget();
        if (target == null) {
            return;
        }
        Set<GlobalPos> unreachable = new HashSet<>(
                golem.getBrain().getMemory(MemoryModuleType.UNREACHABLE_TRANSPORT_BLOCK_POSITIONS)
                        .orElse(Set.of()));
        if (unreachable.add(GlobalPos.of(golem.level().dimension(), target))) {
            if (unreachable.size() > 50) {
                unreachable.remove(unreachable.iterator().next());
            }
            golem.getBrain().setMemory(MemoryModuleType.UNREACHABLE_TRANSPORT_BLOCK_POSITIONS, unreachable);
        }
    }

    @Override
    public boolean tryStartPickup(ServerLevel level, CopperGolem golem, long gameTime) {
        if (this.pickup.getStatus() == Status.RUNNING) {
            return true;
        }
        return this.pickup.tryStart(level, golem, gameTime);
    }

    @Override
    public boolean tickPickup(ServerLevel level, CopperGolem golem, long gameTime) {
        if (this.pickup.getStatus() != Status.RUNNING) {
            return false;
        }
        this.pickup.tickOrStop(level, golem, gameTime);
        return this.pickup.getStatus() == Status.RUNNING;
    }

    @Override
    public void stopPickup(ServerLevel level, CopperGolem golem, long gameTime) {
        if (this.pickup.getStatus() == Status.RUNNING) {
            this.pickup.doStop(level, golem, gameTime);
        }
    }

    private static TransportItemsBetweenContainers createSortingBehavior() {
        return new TransportItemsBetweenContainers(
                1.0F,
                block -> block.is(BlockTags.COPPER_CHESTS),
                block -> block.is(Blocks.CHEST) || block.is(Blocks.TRAPPED_CHEST),
                TRANSPORT_HORIZONTAL_SEARCH,
                TRANSPORT_VERTICAL_SEARCH,
                targetReachedInteractions(),
                onTravelling(),
                shouldQueueForTarget());
    }

    private static Map<ContainerInteractionState, OnTargetReachedInteraction> targetReachedInteractions() {
        return Map.of(
                ContainerInteractionState.PICKUP_ITEM,
                interaction(CopperGolemState.GETTING_ITEM, SoundEvents.COPPER_GOLEM_ITEM_GET),
                ContainerInteractionState.PICKUP_NO_ITEM,
                interaction(CopperGolemState.GETTING_NO_ITEM, SoundEvents.COPPER_GOLEM_ITEM_NO_GET),
                ContainerInteractionState.PLACE_ITEM,
                interaction(CopperGolemState.DROPPING_ITEM, SoundEvents.COPPER_GOLEM_ITEM_DROP),
                ContainerInteractionState.PLACE_NO_ITEM,
                interaction(CopperGolemState.DROPPING_NO_ITEM, SoundEvents.COPPER_GOLEM_ITEM_NO_DROP));
    }

    private static OnTargetReachedInteraction interaction(CopperGolemState state, @Nullable SoundEvent sound) {
        return (body, target, ticksSinceReachingTarget) -> {
            if (!(body instanceof CopperGolem golem)) {
                return;
            }
            Container container = target.container();
            if (ticksSinceReachingTarget == 1) {
                container.startOpen(golem);
                golem.setOpenedChestPos(target.pos());
                golem.setState(state);
            }
            if (ticksSinceReachingTarget == 9 && sound != null) {
                golem.playSound(sound);
            }
            if (ticksSinceReachingTarget == 60) {
                if (container.getEntitiesWithContainerOpen().contains(body)) {
                    container.stopOpen(golem);
                }
                golem.clearOpenedChestPos();
            }
        };
    }

    private static Consumer<PathfinderMob> onTravelling() {
        return body -> {
            if (body instanceof CopperGolem golem) {
                golem.clearOpenedChestPos();
                golem.setState(CopperGolemState.IDLE);
            }
        };
    }

    private static Predicate<TransportItemTarget> shouldQueueForTarget() {
        return target -> target.blockEntity() instanceof ChestBlockEntity chest
                && !chest.getEntitiesWithContainerOpen().isEmpty();
    }
}
