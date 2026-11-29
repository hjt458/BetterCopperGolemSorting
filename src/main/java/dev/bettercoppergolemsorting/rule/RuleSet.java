package dev.bettercoppergolemsorting.rule;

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
        List<SortingRule> matches = findAll(stack);
        return matches.isEmpty() ? Optional.empty() : Optional.of(matches.get(0));
    }

    /**
     * Every rule the stack matches, highest priority first.
     *
     * <p>An item can belong to several strategies at once (two modded creative tabs, a tag and a
     * creative tab, ...). Placement still uses {@link #find} (the first match), but callers that need
     * to know the full picture — the {@code /bettercoppergolemsorting strategies} command, debugging logs —
     * use this.
     */
    public List<SortingRule> findAll(ItemStack stack) {
        if (stack.isEmpty()) {
            return List.of();
        }
        List<SortingRule> matches = new ArrayList<>();
        for (SortingRule rule : rules) {
            if (rule.matchesItem(stack)) {
                matches.add(rule);
            }
        }
        return List.copyOf(matches);
    }

    /**
     * Every rule that accepts <b>all</b> of the given stacks — the "which strategy does this bag of
     * items belong to" query. Empty stacks are ignored; no stacks at all (or only empty ones) has no
     * strategy, so the result is empty rather than every rule.
     */
    public List<SortingRule> findAllMatchingAll(List<ItemStack> stacks) {
        if (stacks.isEmpty()) {
            return List.of();
        }
        List<SortingRule> matches = new ArrayList<>();
        for (SortingRule rule : rules) {
            boolean any = false;
            boolean all = true;
            for (ItemStack stack : stacks) {
                if (stack.isEmpty()) {
                    continue;
                }
                any = true;
                if (!rule.matchesItem(stack)) {
                    all = false;
                    break;
                }
            }
            if (any && all) {
                matches.add(rule);
            }
        }
        return List.copyOf(matches);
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
