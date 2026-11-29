package dev.golemsortingplus.command;

import com.mojang.brigadier.CommandDispatcher;
import dev.golemsortingplus.rule.AutoTabRules;
import dev.golemsortingplus.rule.SortingRule;
import dev.golemsortingplus.sort.StrategyMatcher;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.item.ItemArgument;
import net.minecraft.commands.arguments.item.ItemInput;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * {@code /golemsortingplus strategies [<item>]} — prints every strategy id the item belongs to.
 *
 * <p>Without an argument the main hand item is used, so in game it is just
 * "hold the thing, run the command" — which is also the quickest way to check overlapping creative
 * tabs after installing another mod.
 */
public final class SortingCommand {
    private SortingCommand() {}

    public static void register(RegisterCommandsEvent event) {
        CommandBuildContext buildContext = event.getBuildContext();
        CommandDispatcher<CommandSourceStack> dispatcher = event.getDispatcher();
        dispatcher.register(Commands.literal("golemsortingplus")
                .then(Commands.literal("strategies")
                        .executes(context -> report(context.getSource(), context.getSource().getPlayerOrException().getMainHandItem()))
                        .then(Commands.argument("item", ItemArgument.item(buildContext))
                                .executes(context -> report(
                                        context.getSource(),
                                        ItemArgument.getItem(context, "item").createItemStack(1))))));
    }

    private static int report(CommandSourceStack source, ItemStack stack) {
        if (stack.isEmpty()) {
            source.sendFailure(Component.literal("Hold an item, or pass one: /golemsortingplus strategies <item>"));
            return 0;
        }
        List<SortingRule> rules = StrategyMatcher.matchingRules(stack);
        Component itemName = stack.getHoverName();
        if (rules.isEmpty()) {
            source.sendSuccess(
                    () -> Component.literal(itemName.getString() + " matches no strategy (unmatched_items applies)")
                            .withStyle(ChatFormatting.YELLOW),
                    false);
            return 0;
        }
        source.sendSuccess(
                () -> Component.literal(itemName.getString() + " -> " + rules.size() + " strateg"
                                + (rules.size() == 1 ? "y" : "ies"))
                        .withStyle(ChatFormatting.GREEN),
                false);
        for (int index = 0; index < rules.size(); index++) {
            SortingRule rule = rules.get(index);
            Identifier id = rule.id();
            boolean primary = index == 0;
            String marker = (primary ? "  (used for placement)" : "") + (AutoTabRules.isAuto(id) ? " (auto)" : "");
            source.sendSuccess(
                    () -> Component.literal("  " + id + " (priority " + rule.priority() + ")" + marker)
                            .withStyle(primary ? ChatFormatting.WHITE : ChatFormatting.GRAY),
                    false);
        }
        return rules.size();
    }
}
