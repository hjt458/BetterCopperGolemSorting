package dev.bettercoppergolemsorting.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.bettercoppergolemsorting.SortingConfig;
import dev.bettercoppergolemsorting.courage.CourageData;
import dev.bettercoppergolemsorting.courage.CourageResult;
import dev.bettercoppergolemsorting.courage.CourageService;
import dev.bettercoppergolemsorting.debug.DebugProbe;
import dev.bettercoppergolemsorting.rule.AutoTabRules;
import dev.bettercoppergolemsorting.rule.SortingRule;
import dev.bettercoppergolemsorting.sort.StrategyMatcher;
import dev.bettercoppergolemsorting.state.GolemState;
import dev.bettercoppergolemsorting.state.GolemStateBehavior;
import dev.bettercoppergolemsorting.state.GolemStateMachine;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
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
import net.minecraft.world.entity.animal.golem.CopperGolem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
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
                                                BlockPosArgument.getLoadedBlockPos(context, "pos"))))))
                .then(courageCommand())
                .then(stateCommand())
                .then(Commands.literal("force")
                        .then(Commands.argument("state", StringArgumentType.word())
                                .executes(context -> forceState(
                                        context.getSource(),
                                        StringArgumentType.getString(context, "state")))));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> stateCommand() {
        return Commands.literal("state").executes(context -> showState(context.getSource()));
    }

    private static int showState(CommandSourceStack source) {
        if (!SortingConfig.debug()) {
            source.sendFailure(Component.literal("Set debug_logging = true to inspect state."));
            return 0;
        }
        CopperGolem golem = nearestGolem(source);
        if (golem == null) {
            source.sendFailure(Component.literal("No copper golem within 16 blocks."));
            return 0;
        }
        GolemStateMachine machine = activeMachine(golem);
        if (machine == null) {
            source.sendFailure(Component.literal("Golem has no active state machine."));
            return 0;
        }
        String phase = "-";
        try {
            Object handler = DebugProbe.invoke(machine, "handler", machine.state());
            Object value = DebugProbe.field(handler, "phase");
            phase = String.valueOf(value);
        } catch (RuntimeException ignored) {
            // The current state has no phase field.
        }
        GolemState state = machine.state();
        String phaseText = phase;
        source.sendSuccess(
                () -> Component.literal(String.format(
                        Locale.ROOT,
                        "State %s prev=%s ticks=%d phase=%s target=%s weapon=%s",
                        state,
                        machine.previousState(),
                        machine.ticksInState(source.getLevel().getGameTime()),
                        phaseText,
                        machine.combatTarget() == null
                                ? "-"
                                : machine.combatTarget().getType().toShortString(),
                        machine.weaponSource() == null ? "-" : machine.weaponSource().containerPos())),
                false);
        return 1;
    }

    private static int forceState(CommandSourceStack source, String name) {
        if (!SortingConfig.debug()) {
            source.sendFailure(Component.literal("Set debug_logging = true to force a state."));
            return 0;
        }
        CopperGolem golem = nearestGolem(source);
        if (golem == null) {
            source.sendFailure(Component.literal("No copper golem within 16 blocks."));
            return 0;
        }
        GolemStateMachine machine = activeMachine(golem);
        if (machine == null) {
            source.sendFailure(Component.literal("Golem has no active state machine."));
            return 0;
        }
        GolemState next;
        try {
            next = GolemState.valueOf(name.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            source.sendFailure(Component.literal("Unknown state: " + name));
            return 0;
        }
        DebugProbe.invoke(
                machine,
                "transitionTo",
                next,
                source.getLevel(),
                golem,
                source.getLevel().getGameTime());
        source.sendSuccess(
                () -> Component.literal("Forced state " + machine.state() + " for " + golem.getUUID()),
                false);
        return 1;
    }

    @SuppressWarnings("unchecked")
    private static GolemStateMachine activeMachine(CopperGolem golem) {
        Map<UUID, GolemStateMachine> machines =
                DebugProbe.fieldOf(GolemStateBehavior.class, "ACTIVE_MACHINES");
        return machines.get(golem.getUUID());
    }

    private static LiteralArgumentBuilder<CommandSourceStack> courageCommand() {
        return Commands.literal("courage")
                .executes(context -> showCourage(context.getSource()))
                .then(Commands.literal("set")
                        .then(Commands.argument("value", DoubleArgumentType.doubleArg(-1.0, 1.0))
                                .executes(context -> setCourage(
                                        context.getSource(),
                                        DoubleArgumentType.getDouble(context, "value")))))
                .then(Commands.literal("add")
                        .then(Commands.argument("value", DoubleArgumentType.doubleArg(-1.0, 1.0))
                                .executes(context -> addCourage(
                                        context.getSource(),
                                        DoubleArgumentType.getDouble(context, "value")))));
    }

    private static int showCourage(CommandSourceStack source) {
        CopperGolem golem = nearestGolem(source);
        if (golem == null) {
            source.sendFailure(Component.literal("No copper golem within 16 blocks."));
            return 0;
        }
        CourageData data = CourageService.get(golem);
        CourageResult result = CourageService.result(golem);
        source.sendSuccess(
                () -> Component.literal(String.format(
                        Locale.ROOT,
                        "Courage %s: base=%.3f A=%.3f B=%.3f C=%.3f combat=%.3f stage=%s hp=%.1f/%.1f dmg=%.2f",
                        golem.getUUID(),
                        data.baseCourage(),
                        result.self(),
                        result.threat(),
                        result.environment(),
                        result.combatCourage(),
                        result.stage().id(),
                        golem.getHealth(),
                        golem.getMaxHealth(),
                        attackDamage(golem))),
                false);
        return 1;
    }

    private static int setCourage(CommandSourceStack source, double value) {
        CopperGolem golem = nearestGolem(source);
        if (golem == null) {
            source.sendFailure(Component.literal("No copper golem within 16 blocks."));
            return 0;
        }
        CourageService.update(golem, data -> data.withBaseCourage((float) value));
        return showCourage(source);
    }

    private static int addCourage(CommandSourceStack source, double value) {
        CopperGolem golem = nearestGolem(source);
        if (golem == null) {
            source.sendFailure(Component.literal("No copper golem within 16 blocks."));
            return 0;
        }
        CourageService.addBaseCourage(golem, (float) value);
        return showCourage(source);
    }

    private static double attackDamage(CopperGolem golem) {
        return GolemStateBehavior.attackDamage(golem);
    }

    private static CopperGolem nearestGolem(CommandSourceStack source) {
        var pos = source.getPosition();
        AABB area = new AABB(
                pos.x - 16.0, pos.y - 16.0, pos.z - 16.0,
                pos.x + 16.0, pos.y + 16.0, pos.z + 16.0);
        return source.getLevel().getEntitiesOfClass(CopperGolem.class, area, CopperGolem::isAlive).stream()
                .min(Comparator.comparingDouble(golem -> golem.distanceToSqr(pos)))
                .orElse(null);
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
