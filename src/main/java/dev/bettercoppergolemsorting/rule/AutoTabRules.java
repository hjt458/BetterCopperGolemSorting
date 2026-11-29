package dev.bettercoppergolemsorting.rule;

import dev.bettercoppergolemsorting.BetterCopperGolemSorting;
import dev.bettercoppergolemsorting.SortingConfig;
import dev.bettercoppergolemsorting.sort.CreativeTabIndex;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;

/**
 * Turns the creative tabs other mods add into strategies, so their items can be sorted without
 * shipping a rule file per mod.
 *
 * <p>Only tabs that no explicit rule already classifies are expanded, they get
 * {@link #AUTO_PRIORITY} (below every hand-written rule, so a real rule still decides where an item
 * is placed) and vanilla tabs are never expanded — those are the shipped {@code creative_tabs.json}
 * rules. The switch {@code auto_modded_tabs} turns the whole thing off.
 */
public final class AutoTabRules {
    /** Marks the generated rules: their id path starts with this prefix. */
    private static final String ID_PREFIX = "copper_golem_sorting/auto/";

    /** Never outranks a hand-written rule (which uses {@link RuleParser#DEFAULT_PRIORITY} or higher). */
    public static final int AUTO_PRIORITY = -1;

    /** Every vanilla container a golem may use has 27 slots; auto rules accept all of them. */
    private static final int DEFAULT_SLOTS = 27;

    private AutoTabRules() {}

    public static List<SortingRule> forUncoveredTabs(List<SortingRule> explicitRules) {
        if (!SortingConfig.autoModdedTabs()) {
            return List.of();
        }

        Map<Identifier, Set<Item>> contents = CreativeTabIndex.snapshot();
        // An empty snapshot means the server is not up yet (or the tab index failed to build); in that
        // case keep every category tab instead of silently generating nothing.
        boolean indexAvailable = !contents.isEmpty();
        Set<Identifier> coveredTabs = new HashSet<>();
        for (SortingRule rule : explicitRules) {
            Identifier tab = rule.creativeTab();
            if (tab != null) {
                coveredTabs.add(tab);
            }
        }

        List<SortingRule> generated = new ArrayList<>();
        for (CreativeModeTab tab : CreativeModeTabs.allTabs()) {
            ResourceKey<CreativeModeTab> key =
                    BuiltInRegistries.CREATIVE_MODE_TAB.getResourceKey(tab).orElse(null);
            if (key == null) {
                continue;
            }
            Identifier tabId = key.identifier();
            if ("minecraft".equals(tabId.getNamespace())) {
                continue;
            }
            if (coveredTabs.contains(tabId)) {
                continue;
            }
            if (tab.getType() != CreativeModeTab.Type.CATEGORY) {
                continue;
            }
            if (indexAvailable && contents.getOrDefault(tabId, Set.of()).isEmpty()) {
                continue;
            }
            generated.add(new SortingRule(
                    idFor(tabId),
                    AUTO_PRIORITY,
                    List.of(),
                    null,
                    tabId,
                    0,
                    DEFAULT_SLOTS - 1,
                    64,
                    Fallback.KEEP));
        }

        return List.copyOf(generated);
    }

    /** True when this rule was generated from a creative tab rather than read from a file. */
    public static boolean isAuto(Identifier id) {
        return id.getPath().startsWith(ID_PREFIX);
    }

    private static Identifier idFor(Identifier tabId) {
        return Identifier.fromNamespaceAndPath(
                BetterCopperGolemSorting.MOD_ID, ID_PREFIX + tabId.getNamespace() + "/" + tabId.getPath());
    }
}
