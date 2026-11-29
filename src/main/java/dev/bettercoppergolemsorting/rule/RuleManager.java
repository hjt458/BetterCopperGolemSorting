package dev.bettercoppergolemsorting.rule;

/** Holds the rule set produced by the last datapack reload. Read from the server thread, written on reload. */
public final class RuleManager {
    private static volatile RuleSet current = RuleSet.EMPTY;

    private RuleManager() {}

    public static RuleSet get() {
        return current;
    }

    public static void set(RuleSet ruleSet) {
        current = ruleSet == null ? RuleSet.EMPTY : ruleSet;
    }
}
