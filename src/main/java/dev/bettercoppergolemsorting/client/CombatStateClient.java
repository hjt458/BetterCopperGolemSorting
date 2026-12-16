package dev.bettercoppergolemsorting.client;

import dev.bettercoppergolemsorting.network.CombatStatePayload;
import dev.bettercoppergolemsorting.state.GolemState;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Client-side cache of the golem's synced high-level state.
 */
public final class CombatStateClient {
    private static final Map<Integer, GolemState> STATES = new ConcurrentHashMap<>();

    private CombatStateClient() {
    }

    public static void handle(CombatStatePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (Minecraft.getInstance().level == null) {
                return;
            }
            GolemState[] values = GolemState.values();
            int ordinal = payload.stateOrdinal();
            if (ordinal < 0 || ordinal >= values.length) {
                return;
            }
            GolemState state = values[ordinal];
            if (state == GolemState.IDLE) {
                STATES.remove(payload.entityId());
            } else {
                STATES.put(payload.entityId(), state);
            }
        });
    }

    public static GolemState stateFor(Entity entity) {
        if (entity == null) {
            return GolemState.IDLE;
        }
        return STATES.getOrDefault(entity.getId(), GolemState.IDLE);
    }
}
