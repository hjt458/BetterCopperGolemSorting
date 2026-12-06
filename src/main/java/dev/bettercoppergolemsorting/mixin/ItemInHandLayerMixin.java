package dev.bettercoppergolemsorting.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.entity.state.CopperGolemRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.animal.golem.CopperGolemState;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Orients the offhand tool across the golem's raised forearm, the way a tool is actually held.
 *
 * <p>Vanilla's item layer has already placed the item at the grip point when we rotate here, so the
 * tool spins in place instead of drifting away from the hand.
 */
@Mixin(ItemInHandLayer.class)
public abstract class ItemInHandLayerMixin {
    /**
     * Tuning knobs for the offhand tool orientation. Change these and rebuild; only the copper
     * golem's one-hand tool pose is affected.
     */
    private static final float TOOL_ROT_X = 0.0F;
    private static final float TOOL_ROT_Y = 0.0F;
    private static final float TOOL_ROT_Z = 90.0F;
    @Inject(
            method = "submitArmWithItem",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/item/ItemStackRenderState;submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;III)V"))
    private void bettercoppergolemsorting$uprightOffhandTool(
            ArmedEntityRenderState state,
            ItemStackRenderState item,
            ItemStack stack,
            HumanoidArm arm,
            PoseStack poseStack,
            SubmitNodeCollector collector,
            int lightCoords,
            CallbackInfo ci) {
        if (!(state instanceof CopperGolemRenderState golem)
                || golem.copperGolemState != CopperGolemState.IDLE
                || !golem.getMainHandItemState().isEmpty()) {
            return;
        }
        HumanoidArm offhand = golem.mainArm == HumanoidArm.RIGHT ? HumanoidArm.LEFT : HumanoidArm.RIGHT;
        if (arm != offhand) {
            return;
        }
        ItemStackRenderState offhandItem = offhand == HumanoidArm.LEFT
                ? golem.leftHandItemState
                : golem.rightHandItemState;
        if (offhandItem.isEmpty()) {
            return;
        }
        poseStack.rotateDegrees(Axis.XP, TOOL_ROT_X);
        poseStack.rotateDegrees(Axis.YP, TOOL_ROT_Y);
        poseStack.rotateDegrees(Axis.ZP, TOOL_ROT_Z);
    }
}
