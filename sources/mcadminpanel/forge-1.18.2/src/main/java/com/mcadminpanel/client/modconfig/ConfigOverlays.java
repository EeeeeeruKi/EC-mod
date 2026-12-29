package com.mcadminpanel.client.modconfig;

import com.mcadminpanel.Txt;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mcadminpanel.McAdminPanel;
import com.mcadminpanel.client.JsonSources;
import com.mcadminpanel.client.L10n;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/**
 * "Friendly" display definitions for specific mods' configs, layered on top of auto-detection.
 *
 * <pre>{@code
 * {
 *   "modid": "neoforge",
 *   "name": {"en_us": "NeoForge", "ja_jp": "NeoForge"},
 *   "categories": [ {"id": "debug", "name": {"en_us": "Debug", "ja_jp": "デバッグ"}} ],
 *   "entries": {
 *     "showLoadWarnings": {
 *       "category": "debug", "order": 1, "hidden": false, "recommended": "true",
 *       "label": {"ja_jp": "読み込み警告を表示"},
 *       "description": {"ja_jp": "..."}
 *     }
 *   }
 * }
 * }</pre>
 * Entry keys are the dotted config path. Text values may also be translation keys.
 */
public final class ConfigOverlays {
    public static final String FOLDER = "overlays";

    public record Category(String id, Component name, int order) {
    }

    public record EntryInfo(@Nullable Component label, @Nullable Component description, @Nullable String category,
                            int order, boolean hidden, @Nullable String recommended) {
    }

    public static final class ModOverlay {
        @Nullable
        public Component name;
        public final Map<String, Category> categories = new LinkedHashMap<>();
        public final Map<String, EntryInfo> entries = new HashMap<>();
    }

    private static Map<String, ModOverlay> byMod;

    private ConfigOverlays() {
    }

    public static void reload() {
        Map<String, ModOverlay> map = new HashMap<>();
        for (JsonObject json : JsonSources.load(FOLDER)) {
            try {
                String modId = json.get("modid").getAsString();
                ModOverlay o = map.computeIfAbsent(modId, k -> new ModOverlay());
                if (json.has("name")) o.name = L10n.of(json.get("name"));
                if (json.has("categories")) {
                    int order = o.categories.size();
                    for (JsonElement el : json.getAsJsonArray("categories")) {
                        JsonObject c = el.getAsJsonObject();
                        String id = c.get("id").getAsString();
                        o.categories.put(id, new Category(id, L10n.orElse(c.get("name"), Txt.literal(id)), order++));
                    }
                }
                if (json.has("entries")) {
                    for (Map.Entry<String, JsonElement> e : json.getAsJsonObject("entries").entrySet()) {
                        JsonObject v = e.getValue().getAsJsonObject();
                        o.entries.put(e.getKey(), new EntryInfo(
                                L10n.of(v.get("label")),
                                L10n.of(v.get("description")),
                                v.has("category") ? v.get("category").getAsString() : null,
                                v.has("order") ? v.get("order").getAsInt() : Integer.MAX_VALUE,
                                v.has("hidden") && v.get("hidden").getAsBoolean(),
                                v.has("recommended") ? v.get("recommended").getAsString() : null));
                    }
                }
            } catch (RuntimeException ex) {
                McAdminPanel.LOGGER.warn("Invalid config overlay: {}", ex.toString());
            }
        }
        byMod = map;
    }

    public static Optional<ModOverlay> get(String modId) {
        if (byMod == null) reload();
        return Optional.ofNullable(byMod.get(modId));
    }

    public static List<String> modsWithOverlay() {
        if (byMod == null) reload();
        return new ArrayList<>(byMod.keySet());
    }
}
