package dev.bettercoppergolemsorting.mixin;

import dev.bettercoppergolemsorting.client.ToolUseRenderState;
import net.minecraft.client.renderer.entity.state.CopperGolemRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/**
 * Adds the tool-use tick counter and continuous swing progress to the copper golem render state.
 */
@Mixin(CopperGolemRenderState.class)
public abstract class CopperGolemRenderStateMixin implements ToolUseRenderState {
    @Unique
    private int bettercoppergolemsorting$toolUseTicks;

    @Unique
    private float bettercoppergolemsorting$toolUseProgress;

    @Override
    public void bettercoppergolemsorting$setToolUseTicks(int ticks) {
        this.bettercoppergolemsorting$toolUseTicks = ticks;
    }

    @Override
    public int bettercoppergolemsorting$getToolUseTicks() {
        return this.bettercoppergolemsorting$toolUseTicks;
    }

    @Override
    public void bettercoppergolemsorting$setToolUseProgress(float progress) {
        this.bettercoppergolemsorting$toolUseProgress = progress;
    }

    @Override
    public float bettercoppergolemsorting$getToolUseProgress() {
        return this.bettercoppergolemsorting$toolUseProgress;
    }
}
