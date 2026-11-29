package dev.bettercoppergolemsorting.sort;

import dev.bettercoppergolemsorting.rule.RuleManager;
import dev.bettercoppergolemsorting.rule.SortingRule;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.resources.Identifier;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;

/**
 * "Which strategies does this item / this container belong to?" — the read-only query side of the
 * rule table.
 *
 * <p>An item may match more than one rule: two modded creative tabs can both contain it, or a rule
 * matching a tag can overlap a rule matching a creative tab. A container is matched by its whole
 * contents instead, so a chest of bread matches only the food strategy.
 *
 * <p>Ordering is the same as everywhere else: higher priority first, ties broken by rule id. This is
 * a query only — placement keeps using the first match, and its container decisions come from
 * {@link StrategyResolver}, which is exactly what {@link #containerStrategy(Container)} returns here.
 */
public final class StrategyMatcher {
    private StrategyMatcher() {}

    /** Every rule the stack matches, highest priority first; empty when no rule applies. */
    public static List<SortingRule> matchingRules(ItemStack stack) {
        return RuleManager.get().findAll(stack);
    }

    /** Every rule id the stack matches, highest priority first — the "array of strategy ids" query. */
    public static List<Identifier> matchingStrategyIds(ItemStack stack) {
        return ids(matchingRules(stack));
    }

    /** The rule placement will actually use for this stack, i.e. the highest priority match. */
    public static Optional<SortingRule> primary(ItemStack stack) {
        List<SortingRule> rules = matchingRules(stack);
        return rules.isEmpty() ? Optional.empty() : Optional.of(rules.get(0));
    }

    /**
     * Every rule that accepts all of these stacks at once (e.g. everything inside a chest), highest
     * priority first. Empty stacks are ignored; an empty list means no single strategy covers them.
     */
    public static List<SortingRule> matchingRules(List<ItemStack> stacks) {
        return RuleManager.get().findAllMatchingAll(stacks);
    }

    /**
     * Every rule the container currently belongs to, honouring each rule's slot range. An empty or
     * mixed container belongs to none, which is what makes it accept anything.
     */
    public static List<SortingRule> matchingRules(Container container) {
        return StrategyResolver.matchingRules(container);
    }

    /** Every strategy id the container belongs to; empty means "unclassified". */
    public static List<Identifier> matchingStrategyIds(Container container) {
        return ids(matchingRules(container));
    }

    /** The strategy the container belongs to, empty when it is unclassified and accepts anything. */
    public static Optional<SortingRule> containerStrategy(Container container) {
        return StrategyResolver.containerStrategy(container);
    }

    private static List<Identifier> ids(List<SortingRule> rules) {
        List<Identifier> ids = new ArrayList<>(rules.size());
        for (SortingRule rule : rules) {
            ids.add(rule.id());
        }
        return List.copyOf(ids);
    }
}
