package dev.golemsortingplus.rule;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import net.minecraft.world.item.ItemStack;

/** All loaded rules, ordered so that {@link #find} returns the highest priority match first. */
public final class RuleSet {
    public static final RuleSet EMPTY = new RuleSet(List.of());

    private final List<SortingRule> rules;

    public RuleSet(List<SortingRule> rules) {
        List<SortingRule> sorted = new ArrayList<>(rules);
        // Higher priority wins; ties are broken by rule id so that the result is deterministic
        // no matter in which order the datapack files were read.
        sorted.sort(Comparator.<SortingRule>comparingInt(SortingRule::priority)
                .reversed()
                .thenComparing(rule -> rule.id().toString()));
        this.rules = List.copyOf(sorted);
    }

    public Optional<SortingRule> find(ItemStack stack) {
        for (SortingRule rule : rules) {
            if (rule.matchesItem(stack)) {
                return Optional.of(rule);
            }
        }
        return Optional.empty();
    }

    public List<SortingRule> all() {
        return rules;
    }

    public int size() {
        return rules.size();
    }

    public boolean isEmpty() {
        return rules.isEmpty();
    }
}
