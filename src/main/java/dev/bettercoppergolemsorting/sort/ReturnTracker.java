package dev.bettercoppergolemsorting.sort;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Per-golem bookkeeping for {@code fallback: return_to_source}.
 *
 * <p>Vanilla keeps no memory of which copper chest a golem loaded itself from, so the source has to
 * be recorded when the item is picked up. Three separate pieces of state live here:
 * <ul>
 *   <li>{@code sources} - the copper chest the golem most recently took an item from (5 minute TTL);</li>
 *   <li>{@code returning} - golems that are currently carrying an item back to a copper chest;</li>
 *   <li>{@code blocked} - items that were returned and must not be picked up again for a while,
 *       which is what stops the "take it, find nothing, put it back, take it again" loop.</li>
 * </ul>
 * Everything is keyed by entity UUID and is deliberately independent from the brain memories: vanilla
 * erases {@code VISITED_BLOCK_POSITIONS} / {@code UNREACHABLE_TRANSPORT_BLOCK_POSITIONS} whenever it
 * enters its own cooldown, so a brain memory cannot survive long enough to break the loop.
 */
public final class ReturnTracker {
    /** How long a recorded source chest stays usable. Same scale as vanilla's visited memory. */
    private static final long SOURCE_TTL = 6000L;
    /** Defensive cap so a long-running world cannot grow these maps without bound. */
    private static final int MAX_GOLEMS = 256;

    private static final Map<UUID, SourceRecord> SOURCES = new HashMap<>();
    private static final Map<UUID, BlockPos> RETURNING = new HashMap<>();
    private static final Map<UUID, Map<Item, Long>> BLOCKED = new HashMap<>();

    /** The copper chest an item came from, plus the item it held. */
    public record SourceRecord(BlockPos pos, Item item, long expiresAt) {}

    private ReturnTracker() {}

    public static void recordSource(Mob golem, BlockPos pos, ItemStack picked) {
        if (picked.isEmpty()) {
            return;
        }
        long now = golem.level().getGameTime();
        if (SOURCES.size() > MAX_GOLEMS) {
            SOURCES.entrySet().removeIf(entry -> entry.getValue().expiresAt() < now);
        }
        SOURCES.put(golem.getUUID(), new SourceRecord(pos.immutable(), picked.getItem(), now + SOURCE_TTL));
    }

    /** @return the remembered source position for {@code held}, or {@code null} when unknown/expired */
    public static BlockPos sourceFor(Mob golem, ItemStack held) {
        SourceRecord record = SOURCES.get(golem.getUUID());
        if (record == null) {
            return null;
        }
        if (held.isEmpty()
                || record.expiresAt() < golem.level().getGameTime()
                || record.item() != held.getItem()) {
            SOURCES.remove(golem.getUUID());
            return null;
        }
        return record.pos();
    }

    public static void forgetSource(Mob golem) {
        SOURCES.remove(golem.getUUID());
    }

    public static void markReturning(Mob golem, BlockPos pos) {
        RETURNING.put(golem.getUUID(), pos.immutable());
    }

    public static boolean isReturning(Mob golem) {
        return RETURNING.containsKey(golem.getUUID());
    }

    public static void clearReturning(Mob golem) {
        RETURNING.remove(golem.getUUID());
    }

    public static void blockItem(Mob golem, Item item, long ticks) {
        long now = golem.level().getGameTime();
        if (BLOCKED.size() > MAX_GOLEMS) {
            BLOCKED.values().forEach(map -> map.entrySet().removeIf(entry -> entry.getValue() < now));
        }
        BLOCKED.computeIfAbsent(golem.getUUID(), uuid -> new HashMap<>()).put(item, now + Math.max(1L, ticks));
    }

    public static boolean isBlocked(Mob golem, ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        Map<Item, Long> blocked = BLOCKED.get(golem.getUUID());
        if (blocked == null) {
            return false;
        }
        Long until = blocked.get(stack.getItem());
        if (until == null) {
            return false;
        }
        if (until <= golem.level().getGameTime()) {
            blocked.remove(stack.getItem());
            return false;
        }
        return true;
    }

    public static void clearBlocked(Mob golem, Item item) {
        Map<Item, Long> blocked = BLOCKED.get(golem.getUUID());
        if (blocked != null) {
            blocked.remove(item);
        }
    }
}
