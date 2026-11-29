package dev.golemsortingplus.sort;

import dev.golemsortingplus.GolemSortingPlus;
import dev.golemsortingplus.SortingConfig;
import dev.golemsortingplus.rule.SortingRule;
import java.util.Optional;
import java.util.Set;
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
 * <p>Selection order (per the agreed design):
 * <ol>
 *   <li>the nearest non-empty container whose whole content is accepted by the rule and that has room;</li>
 *   <li>the nearest empty container accepted by the rule;</li>
 *   <li>otherwise no target, so the caller can apply the rule's fallback.</li>
 * </ol>
 * Containers holding items from a different rule are never touched, so a golem will not
 * "contaminate" a chest that belongs to another sorting rule.
 */
public final class TargetFinder {
    private TargetFinder() {}

    public static Optional<TransportItemTarget> find(
            ServerLevel level, Mob golem, ItemStack held, SortingRule rule, AABB searchArea, int chunkRadius) {
        Set<GlobalPos> visited = golem.getBrain()
                .getMemory(MemoryModuleType.VISITED_BLOCK_POSITIONS)
                .orElse(Set.of());
        Set<GlobalPos> unreachable = golem.getBrain()
                .getMemory(MemoryModuleType.UNREACHABLE_TRANSPORT_BLOCK_POSITIONS)
                .orElse(Set.of());

        TransportItemTarget bestMatching = null;
        double bestMatchingDistance = Double.MAX_VALUE;
        TransportItemTarget bestEmpty = null;
        double bestEmptyDistance = Double.MAX_VALUE;
        TransportItemTarget bestBackup = null;
        double bestBackupDistance = Double.MAX_VALUE;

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
                if (isAlreadyVisited(level, pos, state, visited, unreachable)) {
                    continue;
                }
                boolean primaryDestination = rule.matchesBlock(state);
                boolean backupDestination = !primaryDestination && isBackupChest(state);
                if (!primaryDestination && !backupDestination) {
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
                boolean empty = target.container().isEmpty();
                if (primaryDestination) {
                    if (empty) {
                        if (distance < bestEmptyDistance) {
                            bestEmpty = target;
                            bestEmptyDistance = distance;
                        }
                    } else if (PlacementEngine.contentsMatchRule(target.container(), rule)) {
                        if (distance < bestMatchingDistance) {
                            bestMatching = target;
                            bestMatchingDistance = distance;
                        }
                    } else if (SortingConfig.debug()) {
                        GolemSortingPlus.LOGGER.info(
                                "Skipping container at {}: it holds items outside rule {}", pos, rule.id());
                    }
                } else if (empty && distance < bestBackupDistance) {
                    // Nothing of the rule's own type around: park it in a plain empty chest.
                    bestBackup = target;
                    bestBackupDistance = distance;
                }
            }
        }

        // A chest that already holds this rule's items is preferred over an empty one,
        // even when the empty one is closer, so that every item keeps one home.
        TransportItemTarget chosen = bestMatching != null ? bestMatching : bestEmpty != null ? bestEmpty : bestBackup;
        if (SortingConfig.debug()) {
            if (chosen != null) {
                GolemSortingPlus.LOGGER.info(
                        "Rule {} -> container at {} ({})",
                        rule.id(),
                        chosen.pos(),
                        bestMatching != null ? "matching" : bestEmpty != null ? "empty" : "backup chest");
            } else {
                GolemSortingPlus.LOGGER.info(
                        "Rule {} matched but no destination container with room is nearby; the golem keeps holding it",
                        rule.id());
            }
        }
        return Optional.ofNullable(chosen);
    }

    /** A plain chest (never a copper one) that a full-rule-stack can be parked in as a last resort. */
    public static boolean isBackupChest(BlockState state) {
        return SortingConfig.emptyChestBackup()
                && state.getBlock() instanceof ChestBlock
                && !state.is(BlockTags.COPPER_CHESTS);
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
                GolemSortingPlus.LOGGER.info(
                        "No destination for {}; returning it to copper chest at {} ({})",
                        held.getItem(),
                        chosen.pos(),
                        preferredTarget != null ? "source chest" : "nearest chest");
            } else {
                GolemSortingPlus.LOGGER.info(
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
