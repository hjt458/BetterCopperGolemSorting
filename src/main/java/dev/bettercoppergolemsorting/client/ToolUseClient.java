package dev.bettercoppergolemsorting.client;

import dev.bettercoppergolemsorting.network.ToolUsePayload;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Client-side start times for the one-hand tool-use animation.
 *
 * <p>The server sends one packet at trigger time; the renderer asks for the remaining 1..20 tick
 * window. Entries are removed once the window is over, so the map stays small.
 */
public final class ToolUseClient {
    private static final int DURATION_TICKS = 20;
    private static final Map<Integer, Long> START_TIMES = new ConcurrentHashMap<>();

    private ToolUseClient() {
    }

    public static void handle(ToolUsePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (Minecraft.getInstance().level == null) {
                return;
            }
            Entity entity = Minecraft.getInstance().level.getEntity(payload.entityId());
            long start = entity != null
                    ? entity.tickCount
                    : Minecraft.getInstance().level.getGameTime();
            START_TIMES.putIfAbsent(payload.entityId(), start);
        });
    }

    /**
     * @return 1..20 while the animation is running, otherwise 0
     */
    public static int ticksFor(Entity entity) {
        if (entity == null || entity.level() == null) {
            return 0;
        }
        Long start = START_TIMES.get(entity.getId());
        if (start == null) {
            return 0;
        }
        long elapsed = entity.tickCount - start;
        if (elapsed < 0) {
            return 0;
        }
        if (elapsed >= DURATION_TICKS) {
            START_TIMES.remove(entity.getId());
            return 0;
        }
        return (int) elapsed + 1;
    }

    /**
     * Continuous 0..1 progress for the swing, based on the render state's age in ticks.
     */
    public static float progressFor(Entity entity, float ageInTicks) {
        if (entity == null || entity.level() == null) {
            return 0.0F;
        }
        Long start = START_TIMES.get(entity.getId());
        if (start == null) {
            return 0.0F;
        }
        float elapsed = ageInTicks - start;
        if (elapsed < 0.0F) {
            return 0.0F;
        }
        if (elapsed >= DURATION_TICKS) {
            START_TIMES.remove(entity.getId());
            return 0.0F;
        }
        return Mth.clamp(elapsed / DURATION_TICKS, 0.0F, 1.0F);
    }
}
