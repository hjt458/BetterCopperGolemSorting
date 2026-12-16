package dev.bettercoppergolemsorting.sort;

import dev.bettercoppergolemsorting.BetterCopperGolemSorting;
import dev.bettercoppergolemsorting.SortingConfig;
import dev.bettercoppergolemsorting.rule.SortingRule;
import dev.bettercoppergolemsorting.state.combat.WeaponItems;
import dev.bettercoppergolemsorting.state.combat.WeaponSource;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.behavior.TransportItemsBetweenContainers.TransportItemTarget;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

/**
 * Picks the destination container for the currently held stack.
 *
 * <p>A chest's strategy is whatever its contents already belong to (see {@link StrategyResolver}), so
 * the search is:
 * <ol>
 *   <li>the nearest container that already belongs to a strategy accepting {@code held} and has room;</li>
 *   <li>the nearest <b>unclassified</b> container (empty, or holding a mix no rule covers) — it accepts
 *       anything, unless {@code protect_strategy_containers} is on;</li>
 *   <li>otherwise no target, so the caller can apply the rule's fallback.</li>
 * </ol>
 * Containers belonging to a different strategy are never touched, so a golem will not "contaminate" a
 * chest that belongs to another sorting rule. Copper chests are the source side and are never used as
 * a drop target (except when carrying an item back).
 */
public final class TargetFinder {
    private static final long NO_TARGET_LOG_INTERVAL = 200L;
    private static final Map<UUID, Long> LAST_NO_TARGET_LOG = new HashMap<>();

    private TargetFinder() {}

    /**
     * Rate-limits the "no container" debug message. A golem can retry its target search every tick
     * when no chest has room; logging that at INFO once per tick is both noisy and expensive.
     */
    private static boolean shouldLogNoTarget(Mob golem, ServerLevel level) {
        long now = level.getGameTime();
        Long last = LAST_NO_TARGET_LOG.get(golem.getUUID());
        if (last != null && now - last < NO_TARGET_LOG_INTERVAL) {
            return false;
        }
        if (LAST_NO_TARGET_LOG.size() > 64) {
            LAST_NO_TARGET_LOG.entrySet().removeIf(entry -> now - entry.getValue() > 1200L);
        }
        LAST_NO_TARGET_LOG.put(golem.getUUID(), now);
        return true;
    }

    public static Optional<TransportItemTarget> find(
            ServerLevel level, Mob golem, ItemStack held, SortingRule rule, AABB searchArea, int chunkRadius) {
        Set<GlobalPos> visited = golem.getBrain()
                .getMemory(MemoryModuleType.VISITED_BLOCK_POSITIONS)
                .orElse(Set.of());
        Set<GlobalPos> unreachable = golem.getBrain()
                .getMemory(MemoryModuleType.UNREACHABLE_TRANSPORT_BLOCK_POSITIONS)
                .orElse(Set.of());

        TransportItemTarget bestSameStrategy = null;
        double bestSameStrategyDistance = Double.MAX_VALUE;
        TransportItemTarget bestUnclassified = null;
        double bestUnclassifiedDistance = Double.MAX_VALUE;

        ChunkPos origin = ChunkPos.containing(golem.blockPosition());
        for (ChunkPos chunkPos : ChunkPos.rangeClosed(origin, chunkRadius).toList()) {
            LevelChunk chunk = level.getChunkSource().getChunkNow(chunkPos.x(), chunkPos.z());
            if (chunk == null) {
                continue;
            }
            for (BlockEntity blockEntity : chunk.getBlockEntities().values()) {
                if (!(blockEntity instanceof Container)) {
                    continue;
                }
                BlockPos pos = blockEntity.getBlockPos();
                if (!searchArea.contains(pos.getX(), pos.getY(), pos.getZ())) {
                    continue;
                }
                if (blockEntity instanceof BaseContainerBlockEntity locked && locked.isLocked()) {
                    continue;
                }
                BlockState state = blockEntity.getBlockState();
                if (state.is(BlockTags.COPPER_CHESTS)) {
                    // Source side: items come out of copper chests, they never get sorted into one.
                    continue;
                }
                if (isAlreadyVisited(level, pos, state, visited, unreachable)) {
                    continue;
                }

                TransportItemTarget target = TransportItemTarget.tryCreatePossibleTarget(blockEntity, level);
                if (target == null) {
                    continue;
                }
                if (!PlacementEngine.canAccept(target.container(), held, rule)) {
                    continue;
                }

                double distance = pos.distToCenterSqr(golem.position());
                Optional<SortingRule> strategy = StrategyResolver.containerStrategy(target.container());
                if (strategy.isPresent()) {
                    if (!strategy.get().matchesItem(held)) {
                        // The chest belongs to another strategy: never mix items into it.
                        if (SortingConfig.debug()) {
                            BetterCopperGolemSorting.LOGGER.info(
                                    "Skipping container at {}: it belongs to strategy {}", pos, strategy.get().id());
                        }
                        continue;
                    }
                    if (distance < bestSameStrategyDistance) {
                        bestSameStrategy = target;
                        bestSameStrategyDistance = distance;
                    }
                } else {
                    // Empty or mixed: no strategy yet, so it takes anything (unless strict mode).
                    if (SortingConfig.protectStrategyContainers()) {
                        if (SortingConfig.debug()) {
                            BetterCopperGolemSorting.LOGGER.info(
                                    "Skipping container at {}: unclassified and protect_strategy_containers is on",
                                    pos);
                        }
                        continue;
                    }
                    if (distance < bestUnclassifiedDistance) {
                        bestUnclassified = target;
                        bestUnclassifiedDistance = distance;
                    }
                }
            }
        }

        // A container that already belongs to a strategy takes priority over an unclassified one,
        // even when the unclassified one is closer, so that every strategy keeps one home.
        TransportItemTarget chosen = bestSameStrategy != null ? bestSameStrategy : bestUnclassified;
        if (SortingConfig.debug()) {
            if (chosen != null) {
                BetterCopperGolemSorting.LOGGER.info(
                        "Rule {} -> container at {} ({})",
                        rule.id(),
                        chosen.pos(),
                        bestSameStrategy != null ? "same strategy" : "unclassified");
            } else if (shouldLogNoTarget(golem, level)) {
                BetterCopperGolemSorting.LOGGER.info(
                        "Rule {} matched but no container with room for it is nearby; the golem keeps holding it",
                        rule.id());
            }
        }
        return Optional.ofNullable(chosen);
    }

    /**
     * Finds a chest containing a melee tool for a combat episode. Copper chests are preferred, then
     * the nearest other chest. This deliberately does not change the destination search above: a
     * copper chest is a valid weapon source even though it is never a sorting destination.
     */
    public static Optional<WeaponSource> findWeaponSource(ServerLevel level, Mob golem) {
        int horizontal = 32;
        int vertical = 8;
        int chunkRadius = Math.floorDiv(horizontal, 16) + 1;
        AABB searchArea = new AABB(golem.blockPosition()).inflate(horizontal, vertical, horizontal);
        Set<GlobalPos> visited = golem.getBrain()
                .getMemory(MemoryModuleType.VISITED_BLOCK_POSITIONS)
                .orElse(Set.of());
        Set<GlobalPos> unreachable = golem.getBrain()
                .getMemory(MemoryModuleType.UNREACHABLE_TRANSPORT_BLOCK_POSITIONS)
                .orElse(Set.of());

        WeaponSource bestCopper = null;
        double bestCopperDistance = Double.MAX_VALUE;
        WeaponSource bestOther = null;
        double bestOtherDistance = Double.MAX_VALUE;

        ChunkPos origin = ChunkPos.containing(golem.blockPosition());
        for (ChunkPos chunkPos : ChunkPos.rangeClosed(origin, chunkRadius).toList()) {
            LevelChunk chunk = level.getChunkSource().getChunkNow(chunkPos.x(), chunkPos.z());
            if (chunk == null) {
                continue;
            }
            for (BlockEntity blockEntity : chunk.getBlockEntities().values()) {
                if (!(blockEntity instanceof Container)) {
                    continue;
                }
                BlockPos pos = blockEntity.getBlockPos();
                if (!searchArea.contains(pos.getX(), pos.getY(), pos.getZ())) {
                    continue;
                }
                BlockState state = blockEntity.getBlockState();
                if (!(state.getBlock() instanceof ChestBlock)) {
                    continue;
                }
                if (blockEntity instanceof BaseContainerBlockEntity locked && locked.isLocked()) {
                    continue;
                }
                if (ChestBlock.isChestBlockedAt(level, pos)) {
                    continue;
                }
                if (isAlreadyVisited(level, pos, state, visited, unreachable)) {
                    continue;
                }
                TransportItemTarget target = TransportItemTarget.tryCreatePossibleTarget(blockEntity, level);
                if (target == null) {
                    continue;
                }
                int slot = WeaponItems.firstWeaponSlot(target.container());
                if (slot < 0) {
                    continue;
                }
                ItemStack stack = target.container().getItem(slot);
                WeaponSource source = new WeaponSource(pos, slot, stack);
                double distance = pos.distToCenterSqr(golem.position());
                if (state.is(BlockTags.COPPER_CHESTS)) {
                    if (distance < bestCopperDistance) {
                        bestCopper = source;
                        bestCopperDistance = distance;
                    }
                } else if (distance < bestOtherDistance) {
                    bestOther = source;
                    bestOtherDistance = distance;
                }
            }
        }

        return Optional.ofNullable(bestCopper != null ? bestCopper : bestOther);
    }

    /**
     * Picks the copper chest to carry an item back to ({@code fallback: return_to_source}).
     *
     * <p>The chest the golem originally loaded the item from wins whenever it still exists, is
     * reachable and has room, so items go back where the player put them. Otherwise the nearest
     * copper chest with room is used. Only containers holding a {@code #minecraft:copper_chests}
     * block are considered; an empty copper chest is a valid target because this is a drop-off,
     * not a sorted destination.
     *
     * @param preferred the remembered source chest, or {@code null} when unknown
     */
    public static Optional<TransportItemTarget> findReturnChest(
            ServerLevel level,
            Mob golem,
            ItemStack held,
            AABB searchArea,
            int chunkRadius,
            @Nullable BlockPos preferred) {
        Set<GlobalPos> unreachable = golem.getBrain()
                .getMemory(MemoryModuleType.UNREACHABLE_TRANSPORT_BLOCK_POSITIONS)
                .orElse(Set.of());

        TransportItemTarget preferredTarget = null;
        TransportItemTarget nearest = null;
        double nearestDistance = Double.MAX_VALUE;

        ChunkPos origin = ChunkPos.containing(golem.blockPosition());
        for (ChunkPos chunkPos : ChunkPos.rangeClosed(origin, chunkRadius).toList()) {
            LevelChunk chunk = level.getChunkSource().getChunkNow(chunkPos.x(), chunkPos.z());
            if (chunk == null) {
                continue;
            }
            for (BlockEntity blockEntity : chunk.getBlockEntities().values()) {
                BlockPos pos = blockEntity.getBlockPos();
                if (!searchArea.contains(pos.getX(), pos.getY(), pos.getZ())) {
                    continue;
                }
                BlockState state = blockEntity.getBlockState();
                if (!state.is(BlockTags.COPPER_CHESTS)) {
                    continue;
                }
                if (contains(level, pos, unreachable)) {
                    continue;
                }
                if (blockEntity instanceof BaseContainerBlockEntity locked && locked.isLocked()) {
                    continue;
                }
                TransportItemTarget target = TransportItemTarget.tryCreatePossibleTarget(blockEntity, level);
                if (target == null || !hasRoom(target.container(), held)) {
                    continue;
                }
                if (pos.equals(preferred)) {
                    preferredTarget = target;
                } else {
                    double distance = pos.distToCenterSqr(golem.position());
                    if (distance < nearestDistance) {
                        nearest = target;
                        nearestDistance = distance;
                    }
                }
            }
        }

        TransportItemTarget chosen = preferredTarget != null ? preferredTarget : nearest;
        if (SortingConfig.debug()) {
            if (chosen != null) {
                BetterCopperGolemSorting.LOGGER.info(
                        "No destination for {}; returning it to copper chest at {} ({})",
                        held.getItem(),
                        chosen.pos(),
                        preferredTarget != null ? "source chest" : "nearest chest");
            } else if (shouldLogNoTarget(golem, level)) {
                BetterCopperGolemSorting.LOGGER.info(
                        "No destination and no copper chest with room for {}; the golem keeps holding it",
                        held.getItem());
            }
        }
        return Optional.ofNullable(chosen);
    }

    /** Loose capacity check for a return trip: any empty slot, or a same-item stack below its stack size. */
    public static boolean hasRoom(Container container, ItemStack held) {
        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            ItemStack existing = container.getItem(slot);
            if (existing.isEmpty()) {
                return true;
            }
            if (ItemStack.isSameItemSameComponents(existing, held)
                    && existing.getCount() < existing.getMaxStackSize()) {
                return true;
            }
        }
        return false;
    }

    private static boolean isAlreadyVisited(
            ServerLevel level, BlockPos pos, BlockState state, Set<GlobalPos> visited, Set<GlobalPos> unreachable) {
        if (contains(level, pos, visited) || contains(level, pos, unreachable)) {
            return true;
        }
        if (state.getBlock() instanceof ChestBlock
                && state.getValueOrElse(ChestBlock.TYPE, ChestType.SINGLE) != ChestType.SINGLE) {
            BlockPos connected = ChestBlock.getConnectedBlockPos(pos, state);
            return contains(level, connected, visited) || contains(level, connected, unreachable);
        }
        return false;
    }

    private static boolean contains(ServerLevel level, BlockPos pos, Set<GlobalPos> positions) {
        return positions.contains(new GlobalPos(level.dimension(), pos));
    }
}
