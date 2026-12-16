package dev.bettercoppergolemsorting.state;

import dev.bettercoppergolemsorting.BetterCopperGolemSorting;
import dev.bettercoppergolemsorting.state.alert.AlertState;
import dev.bettercoppergolemsorting.state.combat.CombatState;
import dev.bettercoppergolemsorting.state.combat.WeaponSource;
import dev.bettercoppergolemsorting.state.flee.ExitFleeState;
import dev.bettercoppergolemsorting.state.flee.FleePlayDeadState;
import dev.bettercoppergolemsorting.state.flee.FleeRetreatState;
import dev.bettercoppergolemsorting.state.flee.FleeStartState;
import dev.bettercoppergolemsorting.state.normal.DeliveringState;
import dev.bettercoppergolemsorting.state.normal.IdleState;
import dev.bettercoppergolemsorting.state.normal.PickupState;
import dev.bettercoppergolemsorting.state.normal.SortingState;
import dev.bettercoppergolemsorting.network.CombatStatePayload;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.EnumMap;
import java.util.Map;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * Per-golem state machine. It is ticked by one Brain behaviour, {@code GolemStateBehavior}, so the
 * golem still has exactly one tick source.
 */
public final class GolemStateMachine {
    private final GolemStateHost host;
    private final Map<GolemState, GolemStateHandler> handlers = new EnumMap<>(GolemState.class);
    private GolemState state = GolemState.IDLE;
    private GolemState previousState = GolemState.IDLE;
    private long stateEnteredAt;
    private long carryingSince = -1L;
    private boolean running;
    private @Nullable LivingEntity combatTarget;
    private @Nullable LivingEntity alertCandidate;
    private @Nullable WeaponSource weaponSource;
    private long nextAttackTick;
    private long lastPlayDeadTick = Long.MIN_VALUE;
    private boolean retreatedSincePlayDead = true;
    private int retreatMinTicks;
    private long fleeStartedAt = -1L;
    private float currentAttackDamage = Float.NaN;
    private boolean attackDamageDirty = true;

    public GolemStateMachine(GolemStateHost host) {
        this.host = host;
        handlers.put(GolemState.IDLE, new IdleState());
        handlers.put(GolemState.SORTING, new SortingState());
        handlers.put(GolemState.PICKUP, new PickupState());
        handlers.put(GolemState.DELIVERING, new DeliveringState());
        handlers.put(GolemState.ALERT, new AlertState());
        handlers.put(GolemState.COMBAT, new CombatState());
        handlers.put(GolemState.FLEE_START, new FleeStartState());
        handlers.put(GolemState.FLEE_RETREAT, new FleeRetreatState());
        handlers.put(GolemState.FLEE_PLAY_DEAD, new FleePlayDeadState());
        handlers.put(GolemState.EXIT_FLEE, new ExitFleeState());
    }

    public void start(ServerLevel level, CopperGolem golem, long gameTime) {
        if (running) {
            return;
        }
        running = true;
        stateEnteredAt = gameTime;
        attackDamageDirty = true;
        syncState(golem, state);
        handler(state).onEnter(this, level, golem, gameTime);
    }

    public void tick(ServerLevel level, CopperGolem golem, long gameTime) {
        if (!running) {
            start(level, golem, gameTime);
        }
        handler(state).tick(this, level, golem, gameTime);
    }

    public void stop(ServerLevel level, CopperGolem golem, long gameTime) {
        if (!running) {
            return;
        }
        handler(state).onExit(this, level, golem, gameTime);
        running = false;
        attackDamageDirty = true;
        host.stopAllWork(level, golem, gameTime);
        syncState(golem, GolemState.IDLE);
    }

    /**
     * Switches state. The caller must be in the current state's tick/enter path; the old handler's
     * {@code onExit} runs before the new handler's {@code onEnter}.
     */
    public void transitionTo(GolemState next, ServerLevel level, CopperGolem golem, long gameTime) {
        if (!running || next == state) {
            return;
        }
        GolemState previous = state;
        handler(state).onExit(this, level, golem, gameTime);
        previousState = previous;
        state = next;
        stateEnteredAt = gameTime;
        attackDamageDirty = true;
        syncState(golem, next);
        if (dev.bettercoppergolemsorting.SortingConfig.debug()) {
            BetterCopperGolemSorting.LOGGER.info(
                    "Golem {} state {} -> {} at tick {}",
                    golem.getUUID(),
                    previous,
                    next,
                    gameTime);
        }
        handler(state).onEnter(this, level, golem, gameTime);
    }

    public GolemState state() {
        return state;
    }

    public GolemState previousState() {
        return previousState;
    }

    public long ticksInState(long gameTime) {
        return Math.max(0L, gameTime - stateEnteredAt);
    }

    /** Starts measuring how long the golem has been carrying its current item. */
    public void beginCarrying(long gameTime) {
        if (carryingSince < 0L) {
            carryingSince = gameTime;
        }
    }

    public void clearCarrying() {
        carryingSince = -1L;
    }

    public long carryingTicks(long gameTime) {
        return carryingSince < 0L ? 0L : Math.max(0L, gameTime - carryingSince);
    }

    public @Nullable LivingEntity combatTarget() {
        return combatTarget;
    }

    public void setCombatTarget(@Nullable LivingEntity target) {
        combatTarget = target;
    }

    public @Nullable LivingEntity alertCandidate() {
        return alertCandidate;
    }

    public void setAlertCandidate(@Nullable LivingEntity candidate) {
        alertCandidate = candidate;
    }

    public long nextAttackTick() {
        return nextAttackTick;
    }

    public void setNextAttackTick(long tick) {
        nextAttackTick = tick;
    }

    public @Nullable WeaponSource weaponSource() {
        return weaponSource;
    }

    public void setWeaponSource(@Nullable WeaponSource source) {
        weaponSource = source;
    }

    /** True when the main hand still holds the weapon taken from {@link #weaponSource()}. */
    public boolean hasBorrowedWeapon(CopperGolem golem) {
        if (weaponSource == null) {
            return false;
        }
        ItemStack hand = golem.getMainHandItem();
        return !hand.isEmpty() && ItemStack.isSameItem(hand, weaponSource.originalStack());
    }

    /** Marks the start of one flee episode so PLAY_DEAD/RETREAT transitions cannot extend it forever. */
    public void markFleeStart(long gameTime) {
        fleeStartedAt = gameTime;
    }

    public long fleeElapsed(long gameTime) {
        return fleeStartedAt < 0L ? 0L : Math.max(0L, gameTime - fleeStartedAt);
    }

    /** Prevents two play-dead states back-to-back unless a retreat or 200 ticks happened between. */
    public boolean canPlayDead(long gameTime) {
        return retreatedSincePlayDead
                || lastPlayDeadTick == Long.MIN_VALUE
                || gameTime - lastPlayDeadTick >= dev.bettercoppergolemsorting.courage.CourageTuning.PLAY_DEAD_COOLDOWN_TICKS;
    }

    public void markPlayDead(long gameTime) {
        lastPlayDeadTick = gameTime;
        retreatedSincePlayDead = false;
    }

    public void markRetreated() {
        retreatedSincePlayDead = true;
    }

    public int retreatMinTicks() {
        return retreatMinTicks;
    }

    public void setRetreatMinTicks(int ticks) {
        retreatMinTicks = Math.max(0, ticks);
    }

    public GolemStateHost host() {
        return host;
    }

    /** Cached effective attack damage; invalidated on state changes and equipment mutations. */
    public float attackDamage(CopperGolem golem) {
        if (attackDamageDirty || Float.isNaN(currentAttackDamage)) {
            var attribute = golem.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE);
            currentAttackDamage = attribute == null ? 1.0F : (float) attribute.getValue();
            attackDamageDirty = false;
        }
        return currentAttackDamage;
    }

    public void markAttackDamageDirty() {
        attackDamageDirty = true;
    }

    private static void syncState(CopperGolem golem, GolemState state) {
        PacketDistributor.sendToPlayersTrackingEntity(
                golem, CombatStatePayload.of(golem.getId(), state));
    }

    private GolemStateHandler handler(GolemState value) {
        GolemStateHandler result = handlers.get(value);
        if (result == null) {
            throw new IllegalStateException("No handler registered for " + value);
        }
        return result;
    }
}
