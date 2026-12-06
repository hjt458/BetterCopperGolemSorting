package dev.bettercoppergolemsorting.mixin;

import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Copper golems have no attack damage attribute in vanilla, so {@code Mob#doHurtTarget}
 * throws while evaluating the hit. Give them a base attack damage of 1.
 */
@Mixin(CopperGolem.class)
public abstract class CopperGolemAttributesMixin {
    @Inject(method = "createAttributes", at = @At("RETURN"))
    private static void bettercoppergolemsorting$addAttackDamage(CallbackInfoReturnable<AttributeSupplier.Builder> cir) {
        cir.getReturnValue().add(Attributes.ATTACK_DAMAGE, 1.0);
    }
}
