package dev.bettercoppergolemsorting.sort;

import dev.bettercoppergolemsorting.BetterCopperGolemSorting;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

/**
 * "Which creative tab does this item belong to?" — the classification source behind
 * {@code match.creative_tab}.
 *
 * <p>Vanilla builds creative tab contents lazily (client and server both call
 * {@link CreativeModeTabs#tryRebuildTabContents}), so the index is built on first use against the
 * running server and cached until {@link #invalidate()} is called from the datapack reload.
 */
public final class CreativeTabIndex {
    private static volatile Map<Identifier, Set<Item>> cache;
    private static volatile Object cacheOwner;

    private CreativeTabIndex() {}

    public static boolean matches(Identifier tabId, ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        Set<Item> items = index().get(tabId);
        return items != null && items.contains(stack.getItem());
    }

    /** Called from the rule reload so a datapack reload also picks up tab changes (e.g. other mods). */
    public static void invalidate() {
        cache = null;
        cacheOwner = null;
    }

    /**
     * Tab id to item set, building (and caching) the index if needed.
     *
     * <p>Used by the auto rule generation to skip tabs that hold no items at all.
     */
    public static Map<Identifier, Set<Item>> snapshot() {
        return index();
    }

    private static Map<Identifier, Set<Item>> index() {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) {
            return Map.of();
        }
        if (cache != null && cacheOwner == server) {
            return cache;
        }
        synchronized (CreativeTabIndex.class) {
            if (cache != null && cacheOwner == server) {
                return cache;
            }
            Map<Identifier, Set<Item>> built = build(server);
            cache = built;
            cacheOwner = server;
            return built;
        }
    }

    private static Map<Identifier, Set<Item>> build(MinecraftServer server) {
        try {
            CreativeModeTabs.tryRebuildTabContents(
                    server.getWorldData().enabledFeatures(), true, server.registryAccess());
        } catch (RuntimeException failure) {
            BetterCopperGolemSorting.LOGGER.warn("Could not build creative tab contents: {}", failure.toString());
            return Map.of();
        }

        Map<Identifier, Set<Item>> result = new HashMap<>();
        for (CreativeModeTab tab : CreativeModeTabs.allTabs()) {
            ResourceKey<CreativeModeTab> key =
                    BuiltInRegistries.CREATIVE_MODE_TAB.getResourceKey(tab).orElse(null);
            if (key == null) {
                continue;
            }
            Set<Item> items = new HashSet<>();
            for (ItemStack stack : tab.getDisplayItems()) {
                if (!stack.isEmpty()) {
                    items.add(stack.getItem());
                }
            }
            result.put(key.identifier(), Set.copyOf(items));
        }
        BetterCopperGolemSorting.LOGGER.debug("Indexed {} creative tabs for rule matching", result.size());
        return Map.copyOf(result);
    }
}
