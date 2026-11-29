package dev.golemsortingplus;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Common config: a global kill switch, the behaviour for items without any rule, and debug logging. */
public final class SortingConfig {
    /** What a golem does with a held item that no rule matches. */
    public enum UnmatchedMode {
        /** Keep the vanilla behaviour (chest / trapped chest, same-item requirement). */
        VANILLA,
        /** Do not deposit it anywhere; the golem keeps holding it. */
        KEEP,
        /** Try to hand it over anyway, i.e. behave like {@link #VANILLA}, then drop leftovers. */
        DROP
    }

    public static final ModConfigSpec SPEC;
    private static final ModConfigSpec.ConfigValue<Boolean> ENABLED;
    private static final ModConfigSpec.EnumValue<UnmatchedMode> UNMATCHED;
    private static final ModConfigSpec.ConfigValue<Boolean> EMPTY_CHEST_BACKUP;
    private static final ModConfigSpec.ConfigValue<Integer> RETURN_BLOCK_TICKS;
    private static final ModConfigSpec.ConfigValue<Boolean> DEBUG;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        builder.comment("Copper Golem Sorting Plus").push("general");

        ENABLED = builder
                .comment("Master switch. When false the mod does nothing and golems behave exactly like vanilla.")
                .define("enabled", true);

        UNMATCHED = builder
                .comment(
                        "Behaviour for a held item that matches no rule:",
                        "VANILLA - keep the vanilla destination search (chest / trapped chest)",
                        "KEEP    - never deposit it, the golem keeps holding it",
                        "DROP    - deposit like VANILLA and drop whatever does not fit")
                .defineEnum("unmatched_items", UnmatchedMode.VANILLA);

        EMPTY_CHEST_BACKUP = builder
                .comment(
                        "Safety net: when a held item has a rule but no container of its destination type is",
                        "nearby, the golem parks it in the nearest empty plain chest instead of holding it",
                        "forever. Copper chests never count as a backup. Set false to keep holding instead.")
                .define("empty_chest_backup", true);

        RETURN_BLOCK_TICKS = builder
                .comment(
                        "Only used by rules with 'fallback': 'return_to_source'.",
                        "After an item has been carried back to a copper chest, the golem will not pick",
                        "that item up again for this many ticks (20 ticks = 1 second). This is what stops",
                        "the take -> no destination -> return -> take loop. 6000 ticks = 5 minutes.")
                .define("return_block_ticks", 6000);

        DEBUG = builder
                .comment("Log every target search decision. Very chatty, use only while debugging rules.")
                .define("debug_logging", false);

        builder.pop();
        SPEC = builder.build();
    }

    private SortingConfig() {}

    public static boolean enabled() {
        try {
            return ENABLED.get();
        } catch (IllegalStateException notLoaded) {
            // Config is not available during some early data-generation phases; behave as enabled.
            return true;
        }
    }

    public static UnmatchedMode unmatched() {
        try {
            return UNMATCHED.get();
        } catch (IllegalStateException notLoaded) {
            return UnmatchedMode.VANILLA;
        }
    }

    public static boolean emptyChestBackup() {
        try {
            return EMPTY_CHEST_BACKUP.get();
        } catch (IllegalStateException notLoaded) {
            return true;
        }
    }

    public static int returnBlockTicks() {
        try {
            return Math.max(1, RETURN_BLOCK_TICKS.get());
        } catch (IllegalStateException notLoaded) {
            return 6000;
        }
    }

    public static boolean debug() {
        try {
            return DEBUG.get();
        } catch (IllegalStateException notLoaded) {
            return false;
        }
    }
}
