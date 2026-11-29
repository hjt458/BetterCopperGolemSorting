package dev.bettercoppergolemsorting;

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
    private static final ModConfigSpec.ConfigValue<Boolean> PROTECT_STRATEGY_CONTAINERS;
    private static final ModConfigSpec.ConfigValue<Boolean> AUTO_MODDED_TABS;
    private static final ModConfigSpec.ConfigValue<Integer> RETURN_BLOCK_TICKS;
    private static final ModConfigSpec.ConfigValue<Boolean> PICKUP_GROUND_ITEMS;
    private static final ModConfigSpec.ConfigValue<Integer> GROUND_ITEM_MIN_AGE_TICKS;
    private static final ModConfigSpec.ConfigValue<Integer> GROUND_ITEM_SEARCH_RADIUS;
    private static final ModConfigSpec.ConfigValue<Boolean> GROUND_ITEM_ONLY_SORTABLE;
    private static final ModConfigSpec.ConfigValue<Boolean> DEBUG;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        builder.comment("Better Copper Golem Sorting").push("general");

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

        PROTECT_STRATEGY_CONTAINERS = builder
                .comment(
                        "A container's strategy comes from what it already holds. An empty container, or one",
                        "holding a mix no single strategy covers, is 'unclassified' and accepts any item",
                        "(the first item put in decides what it belongs to from then on).",
                        "Set true to only ever fill containers that already belong to a strategy, which means",
                        "nothing can get sorted into a fresh chest until the player seeds it by hand.")
                .define("protect_strategy_containers", false);

        AUTO_MODDED_TABS = builder
                .comment(
                        "Also derive a strategy from every creative tab a mod adds, so their items can be",
                        "sorted without writing a rule file for each mod.",
                        "Only tabs that no explicit rule already mentions are added, they get priority -1",
                        "(so real rules still decide the placement) and they are never created for vanilla tabs.",
                        "Set false to go back to the hand-written rules only.")
                .define("auto_modded_tabs", true);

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
        builder.comment(
                        "Ground pickup: when a golem has nothing to sort (the transport behaviour is cooling",
                        "down) it may walk over and pick up items that have been lying on the ground for a while.",
                        "Higher priority than idling, lower than any actual sorting work.")
                .push("ground_pickup");

        PICKUP_GROUND_ITEMS = builder
                .comment("Master switch for picking items off the ground.")
                .define("pickup_ground_items", true);

        GROUND_ITEM_MIN_AGE_TICKS = builder
                .comment(
                        "How long an item must have been on the ground before it is worth picking up.",
                        "20 ticks = 1 second, 1200 ticks = 60 seconds. Items despawn at 6000 ticks.")
                .define("ground_item_min_age_ticks", 1200);

        GROUND_ITEM_SEARCH_RADIUS = builder
                .comment("Horizontal radius (blocks) the golem looks for dropped items in.")
                .define("ground_item_search_radius", 24);

        GROUND_ITEM_ONLY_SORTABLE = builder
                .comment(
                        "Only pick an item up when a strategy matches it AND a container that can accept it",
                        "exists right now. Keeps the golem from picking up things it could never put down.")
                .define("ground_item_only_sortable", true);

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

    public static boolean protectStrategyContainers() {
        try {
            return PROTECT_STRATEGY_CONTAINERS.get();
        } catch (IllegalStateException notLoaded) {
            return false;
        }
    }

    public static boolean autoModdedTabs() {
        try {
            return AUTO_MODDED_TABS.get();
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

    public static boolean pickupGroundItems() {
        try {
            return PICKUP_GROUND_ITEMS.get();
        } catch (IllegalStateException notLoaded) {
            return true;
        }
    }

    public static int groundItemMinAgeTicks() {
        try {
            return Math.max(0, GROUND_ITEM_MIN_AGE_TICKS.get());
        } catch (IllegalStateException notLoaded) {
            return 1200;
        }
    }

    public static int groundItemSearchRadius() {
        try {
            return Math.max(1, GROUND_ITEM_SEARCH_RADIUS.get());
        } catch (IllegalStateException notLoaded) {
            return 24;
        }
    }

    public static boolean groundItemOnlySortable() {
        try {
            return GROUND_ITEM_ONLY_SORTABLE.get();
        } catch (IllegalStateException notLoaded) {
            return true;
        }
    }
}
