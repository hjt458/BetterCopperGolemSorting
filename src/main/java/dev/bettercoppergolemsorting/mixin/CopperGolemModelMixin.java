package dev.bettercoppergolemsorting.mixin;

import dev.bettercoppergolemsorting.client.CombatRenderState;
import dev.bettercoppergolemsorting.client.ToolUseRenderState;
import dev.bettercoppergolemsorting.state.GolemState;
import net.minecraft.client.animation.KeyframeAnimation;
import net.minecraft.client.model.animal.golem.CopperGolemModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.CopperGolemRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.animal.golem.CopperGolemState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Gives the copper golem a one-handed "carry a tool" pose when the tool sits in its offhand.
 *
 * <p>The vanilla model treats <em>any</em> held item as a two-arm chest-carry: it plays
 * {@code COPPER_GOLEM_WALK_ITEM} and raises both arms. This mixin is client-side only; it leaves the
 * main hand (the transport cargo slot) untouched and only changes the arm that holds the offhand item.
 * No entity data, AI or sync is added: the offhand stack already reaches the render state through
 * {@code ArmedEntityRenderState}.
 */
@Mixin(CopperGolemModel.class)
public abstract class CopperGolemModelMixin {
    @Shadow
    @Final
    private ModelPart rightArm;

    @Shadow
    @Final
    private ModelPart leftArm;

    @Shadow
    @Final
    private KeyframeAnimation walkAnimation;

    @Unique
    private boolean bettercoppergolemsorting$offhandToolPose;

    @Unique
    private boolean bettercoppergolemsorting$combatPose;

    /**
     * Captures the pose decision once per frame. Only IDLE is eligible: during GETTING/DROPPING,
     * {@code translateToHand} uses its scaled interaction transform, and forcing a one-hand pose there
     * would move the item out of the golem's hand.
     */
    @Inject(method = "setupAnim", at = @At("HEAD"))
    private void bettercoppergolemsorting$captureOffhandToolPose(CopperGolemRenderState state, CallbackInfo ci) {
        boolean mainHandEmpty = state.getMainHandItemState().isEmpty();
        boolean offHandFilled = !(state.mainArm == HumanoidArm.RIGHT
                ? state.leftHandItemState
                : state.rightHandItemState)
                .isEmpty();
        this.bettercoppergolemsorting$offhandToolPose =
                state.copperGolemState == CopperGolemState.IDLE && mainHandEmpty && offHandFilled;

        GolemState combatState = state instanceof CombatRenderState combat
                ? combat.bettercoppergolemsorting$getCombatState()
                : GolemState.IDLE;
        this.bettercoppergolemsorting$combatPose =
                combatState == GolemState.COMBAT && !mainHandEmpty;
    }

    /**
     * Runs after vanilla has raised both arms for the held item. Restoring the normal walk first puts
     * the free arm (and the body) back into the ordinary gait; then only the offhand arm is fixed into
     * the carry pose.
     */
    @Inject(
            method = "setupAnim",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/model/animal/golem/CopperGolemModel;poseHeldItemArmsIfStill()V",
                    shift = At.Shift.AFTER))
    private void bettercoppergolemsorting$afterHeldItemPose(CopperGolemRenderState state, CallbackInfo ci) {
        if (this.bettercoppergolemsorting$offhandToolPose) {
            this.walkAnimation.applyWalk(state.walkAnimationPos, state.walkAnimationSpeed, 2.0F, 2.5F);
            this.bettercoppergolemsorting$poseOffhandToolArm(state);
            return;
        }
        if (this.bettercoppergolemsorting$combatPose) {
            this.walkAnimation.applyWalk(state.walkAnimationPos, state.walkAnimationSpeed, 2.0F, 2.5F);
            this.bettercoppergolemsorting$poseMainHandArm(state);
        }
    }

    /**
     * The idle/interaction animations are applied after the walk/held-item branch, so re-apply the
     * offhand pose once at the end to keep the tool arm from being overwritten while standing still.
     */
    @Inject(method = "setupAnim", at = @At("TAIL"))
    private void bettercoppergolemsorting$afterSetupAnim(CopperGolemRenderState state, CallbackInfo ci) {
        if (this.bettercoppergolemsorting$offhandToolPose) {
            ToolUseRenderState toolUse = (ToolUseRenderState) state;
            this.bettercoppergolemsorting$poseOffhandToolArm(state);
            float progress = toolUse.bettercoppergolemsorting$getToolUseProgress();
            if (progress <= 0.0F) {
                return;
            }

            boolean mainArmRight = state.mainArm == HumanoidArm.RIGHT;
            ModelPart offhandArm = mainArmRight ? this.leftArm : this.rightArm;
            offhandArm.xRot = -0.95F - Mth.sin(progress * Mth.PI) * 0.35F;
            return;
        }

        if (this.bettercoppergolemsorting$combatPose) {
            this.bettercoppergolemsorting$poseMainHandArm(state);
            this.bettercoppergolemsorting$applyCombatSwing(state);
        }
    }

    @Unique
    private void bettercoppergolemsorting$poseMainHandArm(CopperGolemRenderState state) {
        boolean mainArmRight = state.mainArm == HumanoidArm.RIGHT;
        ModelPart mainArm = mainArmRight ? this.rightArm : this.leftArm;
        mainArm.xRot = -0.95F;
        mainArm.yRot = mainArmRight ? -0.12F : 0.12F;
        mainArm.zRot = mainArmRight ? -0.06F : 0.06F;
    }

    @Unique
    private void bettercoppergolemsorting$applyCombatSwing(CopperGolemRenderState state) {
        if (state.currentSwing == null
                || state.currentSwing.hand() != InteractionHand.MAIN_HAND
                || state.swingAnimation <= 0.0F) {
            return;
        }
        boolean mainArmRight = state.mainArm == HumanoidArm.RIGHT;
        ModelPart mainArm = mainArmRight ? this.rightArm : this.leftArm;
        mainArm.xRot = -0.95F + Mth.sin(state.swingAnimation * Mth.PI) * 0.75F;
    }

    @Unique
    private void bettercoppergolemsorting$poseOffhandToolArm(CopperGolemRenderState state) {
        boolean mainArmRight = state.mainArm == HumanoidArm.RIGHT;
        ModelPart offhandArm = mainArmRight ? this.leftArm : this.rightArm;
        offhandArm.xRot = -0.95F;
        offhandArm.yRot = mainArmRight ? 0.12F : -0.12F;
        offhandArm.zRot = mainArmRight ? 0.06F : -0.06F;
    }
}
