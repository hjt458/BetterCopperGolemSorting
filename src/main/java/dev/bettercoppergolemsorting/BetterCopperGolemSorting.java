package dev.bettercoppergolemsorting;

import com.mojang.logging.LogUtils;
import dev.bettercoppergolemsorting.command.SortingCommand;
import dev.bettercoppergolemsorting.courage.CourageAttachment;
import dev.bettercoppergolemsorting.event.CourageEvents;
import dev.bettercoppergolemsorting.rule.RuleLoader;
import net.minecraft.resources.Identifier;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddServerReloadListenersEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import org.slf4j.Logger;

/**
 * Entry point of Better Copper Golem Sorting.
 *
 * <p>The mod does not add blocks or items: it replaces the "which container should the held
 * item go into" decision of {@code TransportItemsBetweenContainers}, plus the placement
 * algorithm inside the chosen container, driven by a datapack rule list.
 */
@Mod(BetterCopperGolemSorting.MOD_ID)
public final class BetterCopperGolemSorting {
    public static final String MOD_ID = "bettercoppergolemsorting";
    public static final Logger LOGGER = LogUtils.getLogger();

    public BetterCopperGolemSorting(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.LOCAL, SortingConfig.SPEC);
        CourageAttachment.ATTACHMENTS.register(modBus);
        NeoForge.EVENT_BUS.addListener(CourageEvents::onEntityJoin);
        NeoForge.EVENT_BUS.addListener(CourageEvents::onEntityLeave);
        NeoForge.EVENT_BUS.addListener(CourageEvents::onLivingDeath);
        NeoForge.EVENT_BUS.addListener(BetterCopperGolemSorting::onAddServerReloadListeners);
        NeoForge.EVENT_BUS.addListener(BetterCopperGolemSorting::onRegisterCommands);
    }

    private static void onAddServerReloadListeners(AddServerReloadListenersEvent event) {
        event.addListener(
                Identifier.fromNamespaceAndPath(MOD_ID, "copper_golem_sorting_rules"),
                new RuleLoader());
    }

    private static void onRegisterCommands(RegisterCommandsEvent event) {
        SortingCommand.register(event);
    }
}
