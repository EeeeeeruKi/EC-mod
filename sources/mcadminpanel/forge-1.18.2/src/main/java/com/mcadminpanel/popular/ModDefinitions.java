package com.mcadminpanel.popular;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mcadminpanel.McAdminPanel;
import com.mcadminpanel.data.ConfigEntryData.Kind;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import net.minecraftforge.fml.loading.FMLPaths;
import org.jetbrains.annotations.Nullable;

/**
 * Definitions for the "Popular mods" tab: which config files each mod uses, in which format, and friendly labels for
 * their entries. Loaded from the bundled {@code assets/mcadminpanel/popular/mods.json} plus any
 * {@code config/mcadminpanel/popular/*.json} files (a definition with the same id replaces the bundled one).
 *
 * <p>This class is used on both sides: the dedicated server only needs the file list and entry types, so text fields
 * (labels, descriptions) are kept as raw JSON and turned into components by the client.
 */
public final class ModDefinitions {
    public static final String RESOURCE = "/assets/" + McAdminPanel.MODID + "/popular/mods.json";
    public static final String USER_FOLDER = "popular";

    public enum Side {
        CLIENT, SERVER, BOTH;

        /** True if the mod's files matter on a server, so they can be edited there. */
        public boolean onServer() {
            return this != CLIENT;
        }
    }

    public enum Format {
        JSON, PROPERTIES, INI, COLON, TOML
    }

    /** {@code side} limits a file to one side (e.g. a client-only settings file of a mod that runs on both). */
    public record FileDef(List<String> paths, Format format, boolean restart, @Nullable String reloadCommand,
                          @Nullable Side side) {
        public boolean onServer() {
            return side == null || side.onServer();
        }
    }

    public record CategoryDef(String id, @Nullable JsonElement name) {
    }

    public record EntryDef(String key, @Nullable Kind type, List<String> options, String min, String max,
                           @Nullable String defaultValue, @Nullable String category, int order, boolean hidden,
                           @Nullable String recommended, @Nullable JsonElement label, @Nullable JsonElement description) {
    }

    public record ModDef(String id, int rank, String slug, @Nullable JsonElement name, @Nullable JsonElement summary,
                         @Nullable JsonElement note, Side side, boolean library, List<FileDef> files,
                         List<CategoryDef> categories, Map<String, EntryDef> entries, List<String> aliases) {

        /** The id and the other ids the mod has used (some mods changed their id between versions). */
        public List<String> ids() {
            List<String> out = new ArrayList<>();
            out.add(id);
            out.addAll(aliases);
            return out;
        }

        /**
         * The definition for a config path: an exact match on the dotted path, or a definition without dots that
         * matches the last segment (used where a mod moves keys between sections across versions).
         */
        @Nullable
        public EntryDef entry(List<String> path) {
            EntryDef exact = entries.get(String.join(".", path));
            if (exact != null || path.isEmpty()) return exact;
            String last = path.get(path.size() - 1);
            EntryDef byName = entries.get(last);
            return byName != null && !byName.key().contains(".") ? byName : null;
        }

        public String modrinthUrl() {
            return "https://modrinth.com/mod/" + slug;
        }
    }

    private static List<ModDef> all;

    private ModDefinitions() {
    }

    public static synchronized List<ModDef> all() {
        if (all == null) reload();
        return all;
    }

    public static Optional<ModDef> get(String id) {
        for (ModDef m : all()) {
            if (m.id().equals(id)) return Optional.of(m);
        }
        return Optional.empty();
    }

    public static synchronized void reload() {
        Map<String, ModDef> byId = new LinkedHashMap<>();
        try (InputStream in = ModDefinitions.class.getResourceAsStream(RESOURCE)) {
            if (in != null) {
                try (Reader r = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                    parseInto(JsonParser.parseReader(r).getAsJsonObject(), byId, RESOURCE);
                }
            } else {
                McAdminPanel.LOGGER.warn("Missing {}", RESOURCE);
            }
        } catch (Exception e) {
            McAdminPanel.LOGGER.warn("Failed to read {}: {}", RESOURCE, e.toString());
        }

        Path dir = userDir();
        if (Files.isDirectory(dir)) {
            try (Stream<Path> files = Files.list(dir)) {
                files.filter(p -> p.toString().endsWith(".json")).sorted().forEach(p -> {
                    try (Reader r = Files.newBufferedReader(p, StandardCharsets.UTF_8)) {
                        parseInto(JsonParser.parseReader(r).getAsJsonObject(), byId, p.toString());
                    } catch (Exception e) {
                        McAdminPanel.LOGGER.warn("Failed to read {}: {}", p, e.toString());
                    }
                });
            } catch (IOException e) {
                McAdminPanel.LOGGER.warn("Failed to list {}: {}", dir, e.toString());
            }
        }
        List<ModDef> list = new ArrayList<>(byId.values());
        list.sort(Comparator.comparingInt(ModDef::rank).thenComparing(ModDef::id));
        all = List.copyOf(list);
        ModFileIO.clearCache();
    }

    public static Path userDir() {
        return FMLPaths.CONFIGDIR.get().resolve(McAdminPanel.MODID).resolve(USER_FOLDER);
    }

    static void parseInto(JsonObject root, Map<String, ModDef> out, String source) {
        JsonArray mods = root.has("mods") ? root.getAsJsonArray("mods") : new JsonArray();
        for (JsonElement el : mods) {
            try {
                ModDef def = parseMod(el.getAsJsonObject());
                out.put(def.id(), def);
            } catch (RuntimeException e) {
                McAdminPanel.LOGGER.warn("Invalid mod definition in {}: {}", source, e.toString());
            }
        }
    }

    private static ModDef parseMod(JsonObject o) {
        String id = o.get("id").getAsString();
        List<FileDef> files = new ArrayList<>();
        if (o.has("files")) {
            for (JsonElement el : o.getAsJsonArray("files")) {
                JsonObject f = el.getAsJsonObject();
                List<String> paths = new ArrayList<>();
                JsonElement p = f.get("paths");
                if (p != null && p.isJsonArray()) {
                    for (JsonElement s : p.getAsJsonArray()) paths.add(s.getAsString());
                } else if (p != null) {
                    paths.add(p.getAsString());
                }
                if (paths.isEmpty()) continue;
                files.add(new FileDef(List.copyOf(paths),
                        Format.valueOf(str(f, "format", "json").toUpperCase(Locale.ROOT)),
                        !f.has("restart") || f.get("restart").getAsBoolean(),
                        f.has("reloadCommand") ? f.get("reloadCommand").getAsString() : null,
                        f.has("side") ? Side.valueOf(f.get("side").getAsString().toUpperCase(Locale.ROOT)) : null));
            }
        }
        List<CategoryDef> categories = new ArrayList<>();
        if (o.has("categories")) {
            for (JsonElement el : o.getAsJsonArray("categories")) {
                JsonObject c = el.getAsJsonObject();
                categories.add(new CategoryDef(c.get("id").getAsString(), c.get("name")));
            }
        }
        Map<String, EntryDef> entries = new LinkedHashMap<>();
        if (o.has("entries")) {
            for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("entries").entrySet()) {
                JsonObject v = e.getValue().getAsJsonObject();
                List<String> options = new ArrayList<>();
                if (v.has("options")) {
                    for (JsonElement s : v.getAsJsonArray("options")) options.add(s.getAsString());
                }
                Kind type = null;
                if (v.has("type")) type = Kind.valueOf(v.get("type").getAsString().toUpperCase(Locale.ROOT));
                entries.put(e.getKey(), new EntryDef(e.getKey(), type, List.copyOf(options),
                        str(v, "min", ""), str(v, "max", ""),
                        v.has("default") ? v.get("default").getAsString() : null,
                        v.has("category") ? v.get("category").getAsString() : null,
                        v.has("order") ? v.get("order").getAsInt() : Integer.MAX_VALUE,
                        v.has("hidden") && v.get("hidden").getAsBoolean(),
                        v.has("recommended") ? v.get("recommended").getAsString() : null,
                        v.get("label"), v.get("description")));
            }
        }
        Side side = Side.valueOf(str(o, "side", "client").toUpperCase(Locale.ROOT));
        return new ModDef(id, o.has("rank") ? o.get("rank").getAsInt() : 1000, str(o, "slug", id),
                o.get("name"), o.get("summary"), o.get("note"), side,
                o.has("library") && o.get("library").getAsBoolean(),
                List.copyOf(files), List.copyOf(categories), entries, strings(o, "aliases"));
    }

    private static List<String> strings(JsonObject o, String key) {
        List<String> out = new ArrayList<>();
        if (o.has(key) && o.get(key).isJsonArray()) {
            for (JsonElement el : o.getAsJsonArray(key)) out.add(el.getAsString());
        }
        return List.copyOf(out);
    }

    private static String str(JsonObject o, String key, String fallback) {
        return o.has(key) && !o.get(key).isJsonNull() ? o.get(key).getAsString() : fallback;
    }
}
