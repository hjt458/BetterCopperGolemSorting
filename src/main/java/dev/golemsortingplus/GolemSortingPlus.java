package dev.golemsortingplus;

import com.mojang.logging.LogUtils;
import dev.golemsortingplus.command.SortingCommand;
import dev.golemsortingplus.rule.RuleLoader;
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
 * Entry point of Copper Golem Sorting Plus.
 *
 * <p>The mod does not add blocks or items: it replaces the "which container should the held
 * item go into" decision of {@code TransportItemsBetweenContainers}, plus the placement
 * algorithm inside the chosen container, driven by a datapack rule list.
 */
@Mod(GolemSortingPlus.MOD_ID)
public final class GolemSortingPlus {
    public static final String MOD_ID = "golemsortingplus";
    public static final Logger LOGGER = LogUtils.getLogger();

    public GolemSortingPlus(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.LOCAL, SortingConfig.SPEC);
        NeoForge.EVENT_BUS.addListener(GolemSortingPlus::onAddServerReloadListeners);
        NeoForge.EVENT_BUS.addListener(GolemSortingPlus::onRegisterCommands);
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
