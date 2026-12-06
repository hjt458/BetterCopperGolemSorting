package dev.bettercoppergolemsorting.network;

import dev.bettercoppergolemsorting.BetterCopperGolemSorting;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * Tells the client that a copper golem has just started its one-hand tool-use animation.
 *
 * <p>Only the start is sent. The client derives the 20-tick window from the entity's own tick
 * counter, so no per-tick packet traffic and no entity data are needed.
 */
public record ToolUsePayload(int entityId) implements CustomPacketPayload {
    public static final Type<ToolUsePayload> TYPE = new Type<>(
            Identifier.fromNamespaceAndPath(BetterCopperGolemSorting.MOD_ID, "tool_use"));

    public static final StreamCodec<ByteBuf, ToolUsePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, ToolUsePayload::entityId, ToolUsePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
