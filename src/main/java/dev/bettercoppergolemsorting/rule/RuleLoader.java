package dev.bettercoppergolemsorting.rule;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import dev.bettercoppergolemsorting.BetterCopperGolemSorting;
import dev.bettercoppergolemsorting.SortingConfig;
import dev.bettercoppergolemsorting.sort.CreativeTabIndex;
import java.io.Reader;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;

/** Reads {@code data/<namespace>/copper_golem_sorting/rules/*.json} on every datapack (re)load. */
public final class RuleLoader extends SimplePreparableReloadListener<RuleSet> {
    private static final String DIRECTORY = "copper_golem_sorting/rules";

    @Override
    protected RuleSet prepare(ResourceManager manager, ProfilerFiller profiler) {
        Map<Identifier, Resource> files = manager.listResources(DIRECTORY, id -> id.getPath().endsWith(".json"));
        List<Identifier> ids = new ArrayList<>(files.keySet());
        ids.sort(Comparator.comparing(Identifier::toString));

        List<SortingRule> rules = new ArrayList<>();
        for (Identifier id : ids) {
            try (Reader reader = files.get(id).openAsReader()) {
                JsonElement root = JsonParser.parseReader(reader);
                rules.addAll(RuleParser.parseFile(id, root));
            } catch (Exception exception) {
                BetterCopperGolemSorting.LOGGER.error(
                        "Skipping copper golem sorting rule file {}: {}", id, exception.toString());
                if (SortingConfig.debug()) {
                    BetterCopperGolemSorting.LOGGER.error("Full rule parse failure for {}", id, exception);
                }
            }
        }
        return new RuleSet(rules);
    }

    @Override
    protected void apply(RuleSet preparations, ResourceManager manager, ProfilerFiller profiler) {
        CreativeTabIndex.invalidate();
        // Auto rules need creative tab contents, which only exist once the server is up — so they are
        // expanded here rather than in prepare(), where ServerLifecycleHooks is still empty.
        List<SortingRule> explicit = preparations.all();
        List<SortingRule> auto = AutoTabRules.forUncoveredTabs(explicit);
        List<SortingRule> all = new ArrayList<>(explicit);
        all.addAll(auto);
        RuleManager.set(new RuleSet(all));
        BetterCopperGolemSorting.LOGGER.info("Loaded {} copper golem sorting rule(s)", explicit.size());
        if (!auto.isEmpty()) {
            BetterCopperGolemSorting.LOGGER.info("Auto-added {} from modded creative tabs ({} total)", auto.size(), all.size());
        }
    }
}
