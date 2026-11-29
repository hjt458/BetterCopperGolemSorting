package dev.bettercoppergolemsorting.sort;

import dev.bettercoppergolemsorting.rule.RuleManager;
import dev.bettercoppergolemsorting.rule.RuleSet;
import dev.bettercoppergolemsorting.rule.SortingRule;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;

/**
 * Works out which strategy a container belongs to from what it already holds.
 *
 * <p>This is the single place the rest of the mod asks "what is this container for?", so target
 * selection, the placement re-check and the query command can never disagree:
 * <ul>
 *   <li>a container whose contents all fall inside one rule's slot range belongs to that rule;</li>
 *   <li>an empty container, or one whose contents no rule accepts, is <b>unclassified</b> — it has no
 *       strategy yet and accepts any item. The first item put into it decides which strategy it
 *       belongs to from then on;</li>
 *   <li>copper chests are the source side and are never sorted into, so they are ignored here.</li>
 * </ul>
 * Overlapping rules are resolved the same way as everywhere else: the highest priority rule that
 * accepts the whole container wins.
 */
public final class StrategyResolver {
    private StrategyResolver() {}

    /**
     * Every rule that accepts the whole container, highest priority first.
     *
     * <p>An empty container has no strategy, so the result is empty rather than "every rule" — that
     * keeps an empty chest and a mixed chest in the same "unclassified" bucket.
     */
    public static List<SortingRule> matchingRules(Container container) {
        if (container.isEmpty()) {
            return List.of();
        }
        RuleSet rules = RuleManager.get();
        if (rules.isEmpty()) {
            return List.of();
        }
        List<SortingRule> matches = new ArrayList<>();
        for (SortingRule rule : rules.all()) {
            if (acceptsContents(container, rule)) {
                matches.add(rule);
            }
        }
        return List.copyOf(matches);
    }

    /** The strategy the container currently belongs to; empty when it is unclassified. */
    public static Optional<SortingRule> containerStrategy(Container container) {
        List<SortingRule> matches = matchingRules(container);
        return matches.isEmpty() ? Optional.empty() : Optional.of(matches.get(0));
    }

    /**
     * Whether {@code held} may go into {@code container}.
     *
     * <p>An unclassified container accepts anything (this is what an empty chest or a chest holding
     * a mixed bag becomes); a classified one only accepts items its own strategy accepts, so items
     * never leak into another strategy's chest.
     */
    public static boolean accepts(Container container, ItemStack held) {
        if (held.isEmpty()) {
            return false;
        }
        Optional<SortingRule> strategy = containerStrategy(container);
        return strategy.isEmpty() || strategy.get().matchesItem(held);
    }

    /** Whether every non-empty slot inside {@code rule}'s slot range holds an item the rule accepts. */
    static boolean acceptsContents(Container container, SortingRule rule) {
        int lastSlot = Math.min(rule.slotTo(), container.getContainerSize() - 1);
        for (int slot = rule.slotFrom(); slot <= lastSlot; slot++) {
            ItemStack existing = container.getItem(slot);
            if (!existing.isEmpty() && !rule.matchesItem(existing)) {
                return false;
            }
        }
        return true;
    }
}
