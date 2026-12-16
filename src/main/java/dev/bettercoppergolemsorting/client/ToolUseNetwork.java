package dev.bettercoppergolemsorting.client;

import dev.bettercoppergolemsorting.BetterCopperGolemSorting;
import dev.bettercoppergolemsorting.network.CombatStatePayload;
import dev.bettercoppergolemsorting.network.ToolUsePayload;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/**
 * Client-only payload registration. Keeping it out of the common event class means the dedicated
 * server never touches {@link ToolUseClient}.
 */
@EventBusSubscriber(modid = BetterCopperGolemSorting.MOD_ID, value = Dist.CLIENT)
public final class ToolUseNetwork {
    private ToolUseNetwork() {
    }

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(
                ToolUsePayload.TYPE, ToolUsePayload.STREAM_CODEC, ToolUseClient::handle);
        event.registrar("1").playToClient(
                CombatStatePayload.TYPE, CombatStatePayload.STREAM_CODEC, CombatStateClient::handle);
    }
}
