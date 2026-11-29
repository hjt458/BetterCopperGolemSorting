package dev.golemsortingplus.rule;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import org.jetbrains.annotations.Nullable;

/**
 * Parses one rule file into rules.
 *
 * <p>A file contains either a single rule object or an array of rule objects:
 * <pre>{@code
 * {
 *   "priority": 100,
 *   "match": { "tag": "c:gems" },
 *   "destination": { "block": "minecraft:barrel" },
 *   "slots": { "from": 0, "to": 26 },
 *   "max_per_slot": 64,
 *   "fallback": "keep"
 * }
 * }</pre>
 */
public final class RuleParser {
    private static final int ANY_SLOT_MAX = 255;
    private static final int DEFAULT_MAX_PER_SLOT = 64;

    private RuleParser() {}

    public static List<SortingRule> parseFile(Identifier fileId, JsonElement root) {
        List<SortingRule> rules = new ArrayList<>();
        if (root.isJsonArray()) {
            JsonArray array = root.getAsJsonArray();
            for (int i = 0; i < array.size(); i++) {
                Identifier ruleId = Identifier.fromNamespaceAndPath(fileId.getNamespace(), fileId.getPath() + "_" + i);
                rules.add(parseRule(ruleId, array.get(i)));
            }
        } else {
            rules.add(parseRule(fileId, root));
        }
        return rules;
    }

    private static SortingRule parseRule(Identifier ruleId, JsonElement element) {
        if (!element.isJsonObject()) {
            throw new IllegalArgumentException("rule " + ruleId + " is not a JSON object");
        }
        JsonObject json = element.getAsJsonObject();

        int priority = optionalInt(json, "priority", 0);
        MatchSpec match = parseMatch(ruleId, json);
        DestinationSpec destination = parseDestination(ruleId, json);
        int[] slots = parseSlots(ruleId, json);
        int maxPerSlot = optionalInt(json, "max_per_slot", DEFAULT_MAX_PER_SLOT);
        Fallback fallback = json.has("fallback")
                ? Fallback.parse(json.get("fallback").getAsString())
                : Fallback.KEEP;

        return new SortingRule(
                ruleId,
                priority,
                match.items(),
                match.tag(),
                destination.blocks(),
                destination.tag(),
                slots[0],
                slots[1],
                maxPerSlot,
                fallback);
    }

    private static MatchSpec parseMatch(Identifier ruleId, JsonObject json) {
        if (!json.has("match") || !json.get("match").isJsonObject()) {
            throw new IllegalArgumentException("rule " + ruleId + " has no match object");
        }
        JsonObject match = json.getAsJsonObject("match");

        List<Item> items = new ArrayList<>();
        if (match.has("item")) {
            items.add(resolveItem(ruleId, match.get("item").getAsString()));
        }
        collectStrings(match, "items", value -> items.add(resolveItem(ruleId, value)));

        TagKey<Item> tag = null;
        if (match.has("tag")) {
            tag = TagKey.create(Registries.ITEM, parseId(ruleId, match.get("tag").getAsString()));
        }
        return new MatchSpec(items, tag);
    }

    private static DestinationSpec parseDestination(Identifier ruleId, JsonObject json) {
        if (!json.has("destination") || !json.get("destination").isJsonObject()) {
            throw new IllegalArgumentException("rule " + ruleId + " has no destination object");
        }
        JsonObject destination = json.getAsJsonObject("destination");

        List<Block> blocks = new ArrayList<>();
        if (destination.has("block")) {
            blocks.add(resolveBlock(ruleId, destination.get("block").getAsString()));
        }
        collectStrings(destination, "blocks", value -> blocks.add(resolveBlock(ruleId, value)));

        TagKey<Block> tag = null;
        if (destination.has("tag")) {
            tag = TagKey.create(Registries.BLOCK, parseId(ruleId, destination.get("tag").getAsString()));
        }
        return new DestinationSpec(blocks, tag);
    }

    private static int[] parseSlots(Identifier ruleId, JsonObject json) {
        if (!json.has("slots") || !json.get("slots").isJsonObject()) {
            return new int[] {0, ANY_SLOT_MAX};
        }
        JsonObject slots = json.getAsJsonObject("slots");
        int from = optionalInt(slots, "from", 0);
        int to = optionalInt(slots, "to", ANY_SLOT_MAX);
        if (from < 0 || to < from || to > ANY_SLOT_MAX) {
            throw new IllegalArgumentException("rule " + ruleId + " has an invalid slot range " + from + ".." + to);
        }
        return new int[] {from, to};
    }

    private static int optionalInt(JsonObject json, String key, int fallback) {
        return json.has(key) ? json.get(key).getAsInt() : fallback;
    }

    private static void collectStrings(JsonObject json, String key, java.util.function.Consumer<String> consumer) {
        if (!json.has(key)) {
            return;
        }
        JsonElement element = json.get(key);
        if (!element.isJsonArray()) {
            throw new IllegalArgumentException("'" + key + "' must be an array");
        }
        for (JsonElement entry : element.getAsJsonArray()) {
            consumer.accept(entry.getAsString());
        }
    }

    private static Identifier parseId(Identifier ruleId, String raw) {
        Identifier id = Identifier.tryParse(raw);
        if (id == null) {
            throw new IllegalArgumentException("rule " + ruleId + " has an invalid id '" + raw + "'");
        }
        return id;
    }

    private static Item resolveItem(Identifier ruleId, String raw) {
        Identifier id = parseId(ruleId, raw);
        Item item = BuiltInRegistries.ITEM.getValue(id);
        if (item == null || item == Items.AIR) {
            throw new IllegalArgumentException("rule " + ruleId + " refers to unknown item '" + raw + "'");
        }
        return item;
    }

    private static Block resolveBlock(Identifier ruleId, String raw) {
        Identifier id = parseId(ruleId, raw);
        Block block = BuiltInRegistries.BLOCK.getValue(id);
        if (block == null) {
            throw new IllegalArgumentException("rule " + ruleId + " refers to unknown block '" + raw + "'");
        }
        return block;
    }

    private record MatchSpec(List<Item> items, @Nullable TagKey<Item> tag) {}

    private record DestinationSpec(List<Block> blocks, @Nullable TagKey<Block> tag) {}
}
