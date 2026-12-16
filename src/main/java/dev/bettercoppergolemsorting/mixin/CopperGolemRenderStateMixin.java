package dev.bettercoppergolemsorting.mixin;

import dev.bettercoppergolemsorting.client.CombatRenderState;
import dev.bettercoppergolemsorting.client.ToolUseRenderState;
import dev.bettercoppergolemsorting.state.GolemState;
import net.minecraft.client.renderer.entity.state.CopperGolemRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/**
 * Adds the tool-use tick counter, continuous swing progress and the synced state-machine state to
 * the copper golem render state.
 */
@Mixin(CopperGolemRenderState.class)
public abstract class CopperGolemRenderStateMixin implements ToolUseRenderState, CombatRenderState {
    @Unique
    private int bettercoppergolemsorting$toolUseTicks;

    @Unique
    private float bettercoppergolemsorting$toolUseProgress;

    @Unique
    private GolemState bettercoppergolemsorting$combatState = GolemState.IDLE;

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

    @Override
    public void bettercoppergolemsorting$setCombatState(GolemState state) {
        this.bettercoppergolemsorting$combatState = state;
    }

    @Override
    public GolemState bettercoppergolemsorting$getCombatState() {
        return this.bettercoppergolemsorting$combatState;
    }
}
