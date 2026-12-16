package dev.bettercoppergolemsorting.event;

import dev.bettercoppergolemsorting.BetterCopperGolemSorting;
import dev.bettercoppergolemsorting.network.ToolUsePayload;
import dev.bettercoppergolemsorting.state.GolemStateBehavior;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import net.minecraft.world.entity.animal.golem.CopperGolemState;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Server-authoritative trigger for the one-hand tool-use animation.
 *
 * <p>The golem class itself is not mixed into: forcing its static initializer during bootstrap
 * breaks entity data serializer registration. This event runs before {@code mobInteract}, so the
 * vanilla empty-hand "throw the cargo back" path is skipped only when the animation actually starts.
 */
@EventBusSubscriber(modid = BetterCopperGolemSorting.MOD_ID)
public final class ToolUseEvents {
    private static final int COOLDOWN_TICKS = 20;
    private static final Map<UUID, Long> COOLDOWNS = new ConcurrentHashMap<>();

    private ToolUseEvents() {
    }

    @SubscribeEvent
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        if (!(event.getTarget() instanceof CopperGolem golem)) {
            return;
        }
        Player player = event.getEntity();
        if (player.level().isClientSide() || player.isSpectator()) {
            return;
        }
        if (GolemStateBehavior.isCombatLocked(golem)) {
            event.setCancellationResult(InteractionResult.FAIL);
            event.setCanceled(true);
            return;
        }
        if (event.getHand() != InteractionHand.MAIN_HAND
                || player.isSecondaryUseActive()
                || !player.getMainHandItem().isEmpty()) {
            return;
        }
        if (!golem.isAlive()
                || golem.getState() != CopperGolemState.IDLE
                || !golem.getMainHandItem().isEmpty()) {
            return;
        }
        if (!isTool(golem.getItemBySlot(EquipmentSlot.OFFHAND))) {
            return;
        }

        long now = golem.level().getGameTime();
        Long until = COOLDOWNS.get(golem.getUUID());
        if (until != null && until > now) {
            return;
        }
        COOLDOWNS.entrySet().removeIf(entry -> entry.getValue() <= now - 200L);
        COOLDOWNS.put(golem.getUUID(), now + COOLDOWN_TICKS);

        PacketDistributor.sendToPlayersTrackingEntity(golem, new ToolUsePayload(golem.getId()));
        event.setCancellationResult(InteractionResult.SUCCESS_SERVER);
        event.setCanceled(true);
    }

    private static boolean isTool(ItemStack stack) {
        return stack.is(ItemTags.PICKAXES)
                || stack.is(ItemTags.SWORDS)
                || stack.is(ItemTags.AXES)
                || stack.is(ItemTags.SHOVELS)
                || stack.is(ItemTags.HOES)
                || stack.has(DataComponents.TOOL);
    }
}
