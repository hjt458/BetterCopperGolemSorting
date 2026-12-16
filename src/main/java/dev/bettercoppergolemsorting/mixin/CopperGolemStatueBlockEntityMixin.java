package dev.bettercoppergolemsorting.mixin;

import com.mojang.serialization.DataResult;
import dev.bettercoppergolemsorting.courage.CourageData;
import dev.bettercoppergolemsorting.courage.CourageService;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.entity.CopperGolemStatueBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Persists CourageData across the copper golem <-> statue round trip. */
@Mixin(CopperGolemStatueBlockEntity.class)
public abstract class CopperGolemStatueBlockEntityMixin {
    private static final String COURAGE_KEY = "courage";

    @Inject(method = "createStatue", at = @At("TAIL"))
    private void golemsorting$saveCourage(CopperGolem golem, CallbackInfo ci) {
        CopperGolemStatueBlockEntity self = (CopperGolemStatueBlockEntity) (Object) this;
        DataResult<Tag> encoded =
                CourageData.CODEC.codec().encodeStart(NbtOps.INSTANCE, CourageService.get(golem));
        Tag tag = encoded.result().orElse(null);
        if (tag == null) {
            return;
        }
        CompoundTag custom = new CompoundTag();
        custom.put(COURAGE_KEY, tag);
        self.setComponents(DataComponentMap.builder()
                .addAll(self.components())
                .set(DataComponents.CUSTOM_DATA, CustomData.of(custom))
                .build());
        self.setChanged();
    }

    @Inject(method = "removeStatue", at = @At("RETURN"))
    private void golemsorting$restoreCourage(
            BlockState state, CallbackInfoReturnable<CopperGolem> cir) {
        CopperGolem golem = cir.getReturnValue();
        if (golem == null) {
            return;
        }
        CopperGolemStatueBlockEntity self = (CopperGolemStatueBlockEntity) (Object) this;
        CustomData custom = self.components().get(DataComponents.CUSTOM_DATA);
        if (custom == null || !custom.contains(COURAGE_KEY)) {
            return;
        }
        CompoundTag tag = custom.copyTag();
        DataResult<CourageData> decoded =
                CourageData.CODEC.codec().parse(NbtOps.INSTANCE, tag.get(COURAGE_KEY));
        decoded.result().ifPresent(data -> CourageService.set(golem, data));
    }
}
