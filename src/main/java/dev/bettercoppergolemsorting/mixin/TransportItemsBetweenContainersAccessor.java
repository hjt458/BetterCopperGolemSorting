package dev.bettercoppergolemsorting.mixin;

import dev.bettercoppergolemsorting.state.GolemSortingTransportAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.behavior.TransportItemsBetweenContainers;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(TransportItemsBetweenContainers.class)
public abstract class TransportItemsBetweenContainersAccessor implements GolemSortingTransportAccess {
    @Shadow
    @Nullable
    private TransportItemsBetweenContainers.TransportItemTarget target;

    @Override
    public @Nullable BlockPos golemsortingplus$currentTarget() {
        return this.target == null ? null : this.target.pos();
    }
}
