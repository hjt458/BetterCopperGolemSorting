package dev.bettercoppergolemsorting.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.bettercoppergolemsorting.rule.AutoTabRules;
import dev.bettercoppergolemsorting.rule.SortingRule;
import dev.bettercoppergolemsorting.sort.StrategyMatcher;
import java.util.List;
import java.util.Optional;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.commands.arguments.item.ItemArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * {@code /bettercoppergolemsorting strategies ...} — the read side of the rule table.
 *
 * <ul>
 *   <li>{@code strategies} — every strategy the main hand item belongs to;</li>
 *   <li>{@code strategies item <item>} — same, for an explicit item id;</li>
 *   <li>{@code strategies block <x> <y> <z>} — which strategy a container's contents make it belong
 *       to (or that it is unclassified and therefore accepts anything).</li>
 * </ul>
 *
 * <p>Without an item argument the command is just "hold the thing, run the command", which is also the
 * quickest way to check overlapping creative tabs after installing another mod.
 */
public final class SortingCommand {
    private SortingCommand() {}

    public static void register(RegisterCommandsEvent event) {
        CommandBuildContext buildContext = event.getBuildContext();
        CommandDispatcher<CommandSourceStack> dispatcher = event.getDispatcher();
        // The full mod id is a mouthful; register a short alias next to it.
        dispatcher.register(root("bettercoppergolemsorting", buildContext));
        dispatcher.register(root("bcgs", buildContext));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> root(String name, CommandBuildContext buildContext) {
        return Commands.literal(name)
                .then(Commands.literal("strategies")
                        .executes(context -> report(
                                context.getSource(),
                                context.getSource().getPlayerOrException().getMainHandItem()))
                        .then(Commands.argument("item", ItemArgument.item(buildContext))
                                .executes(context -> report(
                                        context.getSource(),
                                        ItemArgument.getItem(context, "item").createItemStack(1))))
                        .then(Commands.literal("block")
                                .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                        .executes(context -> reportBlock(
                                                context.getSource(),
                                                BlockPosArgument.getLoadedBlockPos(context, "pos"))))));
    }

    private static int report(CommandSourceStack source, ItemStack stack) {
        if (stack.isEmpty()) {
            source.sendFailure(Component.literal("Hold an item, or pass one: /bettercoppergolemsorting strategies <item>"));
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
            boolean primary = index == 0;
            boolean auto = AutoTabRules.isAuto(rule.id());
            source.sendSuccess(
                    () -> Component.literal("  " + describe(rule, primary, auto))
                            .withStyle(primary ? ChatFormatting.WHITE : ChatFormatting.GRAY),
                    false);
        }
        return rules.size();
    }

    private static int reportBlock(CommandSourceStack source, BlockPos pos) {
        ServerLevel level = source.getLevel();
        BlockEntity blockEntity = level.getBlockEntity(pos);
        if (!(blockEntity instanceof Container container)) {
            source.sendFailure(Component.literal(pos.toShortString() + " is not a container"));
            return 0;
        }
        int nonEmpty = 0;
        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            if (!container.getItem(slot).isEmpty()) {
                nonEmpty++;
            }
        }
        Optional<SortingRule> strategy = StrategyMatcher.containerStrategy(container);
        if (strategy.isEmpty()) {
            int filled = nonEmpty;
            source.sendSuccess(
                    () -> Component.literal(pos.toShortString() + " is unclassified -> accepts anything ("
                                    + filled + " non-empty slot(s))")
                            .withStyle(ChatFormatting.YELLOW),
                    false);
            return 0;
        }
        SortingRule rule = strategy.get();
        boolean auto = AutoTabRules.isAuto(rule.id());
        source.sendSuccess(
                () -> Component.literal(pos.toShortString() + " -> " + describe(rule, true, auto))
                        .withStyle(ChatFormatting.GREEN),
                false);
        return 1;
    }

    private static String describe(SortingRule rule, boolean primary, boolean auto) {
        Identifier id = rule.id();
        String marker = (primary ? "  (used for placement)" : "") + (auto ? " (auto)" : "");
        return id + " (priority " + rule.priority() + ")" + marker;
    }
}
