package dev.bettercoppergolemsorting.network;

import dev.bettercoppergolemsorting.BetterCopperGolemSorting;
import dev.bettercoppergolemsorting.state.GolemState;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * Tells tracking clients which high-level state the golem is in, so the combat/flee pose can be
 * rendered without storing any mod data on the entity itself.
 */
public record CombatStatePayload(int entityId, int stateOrdinal) implements CustomPacketPayload {
    public static final Type<CombatStatePayload> TYPE = new Type<>(
            Identifier.fromNamespaceAndPath(BetterCopperGolemSorting.MOD_ID, "combat_state"));

    public static final StreamCodec<ByteBuf, CombatStatePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, CombatStatePayload::entityId,
            ByteBufCodecs.VAR_INT, CombatStatePayload::stateOrdinal,
            CombatStatePayload::new);

    public static CombatStatePayload of(int entityId, GolemState state) {
        return new CombatStatePayload(entityId, state.ordinal());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
