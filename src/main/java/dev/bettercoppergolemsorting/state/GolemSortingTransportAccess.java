package dev.bettercoppergolemsorting.state;

import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

/**
 * Read-only access to the transport behavior's current target for stall handling.
 */
public interface GolemSortingTransportAccess {
    @Nullable
    BlockPos golemsortingplus$currentTarget();
}
