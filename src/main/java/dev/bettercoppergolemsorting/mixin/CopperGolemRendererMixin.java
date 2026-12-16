package dev.bettercoppergolemsorting.mixin;

import dev.bettercoppergolemsorting.client.CombatRenderState;
import dev.bettercoppergolemsorting.client.CombatStateClient;
import dev.bettercoppergolemsorting.client.ToolUseClient;
import dev.bettercoppergolemsorting.client.ToolUseRenderState;
import net.minecraft.client.renderer.entity.CopperGolemRenderer;
import net.minecraft.client.renderer.entity.state.CopperGolemRenderState;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Copies the client-derived tool-use window onto the per-frame render state. The window is derived
 * from the entity's own tick counter, so no animation timer is stored on the entity.
 */
@Mixin(CopperGolemRenderer.class)
public abstract class CopperGolemRendererMixin {
    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void bettercoppergolemsorting$extractToolUseState(
            CopperGolem entity, CopperGolemRenderState state, float partialTicks, CallbackInfo ci) {
        ToolUseRenderState renderState = (ToolUseRenderState) state;
        int ticks = ToolUseClient.ticksFor(entity);
        renderState.bettercoppergolemsorting$setToolUseTicks(ticks);
        renderState.bettercoppergolemsorting$setToolUseProgress(
                ToolUseClient.progressFor(entity, state.ageInTicks));
        ((CombatRenderState) state)
                .bettercoppergolemsorting$setCombatState(CombatStateClient.stateFor(entity));
    }
}
