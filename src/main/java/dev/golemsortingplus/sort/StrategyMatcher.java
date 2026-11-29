package dev.golemsortingplus.sort;

import dev.golemsortingplus.rule.RuleManager;
import dev.golemsortingplus.rule.SortingRule;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/**
 * "Which strategies does this item belong to?" — the read-only query side of the rule table.
 *
 * <p>An item may match more than one rule: two modded creative tabs can both contain it, or a rule
 * matching a tag can overlap a rule matching a creative tab. Ordering is the same as everywhere
 * else: higher priority first, ties broken by rule id.
 *
 * <p>This is a query only. Placement still uses the first match ({@link RuleManager#get()}.
 * {@code find(...)}), so the extra strategies are informational until they get wired in.
 */
public final class StrategyMatcher {
    private StrategyMatcher() {}

    /** Every rule the stack matches, highest priority first; empty when no rule applies. */
    public static List<SortingRule> matchingRules(ItemStack stack) {
        return RuleManager.get().findAll(stack);
    }

    /** Every matching rule id, highest priority first — the "array of strategy ids" query. */
    public static List<Identifier> matchingStrategyIds(ItemStack stack) {
        List<SortingRule> rules = matchingRules(stack);
        List<Identifier> ids = new ArrayList<>(rules.size());
        for (SortingRule rule : rules) {
            ids.add(rule.id());
        }
        return List.copyOf(ids);
    }

    /** The rule placement will actually use for this stack, i.e. the highest priority match. */
    public static SortingRule primary(ItemStack stack) {
        List<SortingRule> rules = matchingRules(stack);
        return rules.isEmpty() ? null : rules.get(0);
    }
}
