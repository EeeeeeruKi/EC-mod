package com.mcadminpanel.popular;

import com.electronwill.nightconfig.core.UnmodifiableConfig;
import com.electronwill.nightconfig.core.file.CommentedFileConfig;
import com.electronwill.nightconfig.toml.TomlFormat;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.mcadminpanel.data.ConfigEntryData;
import com.mcadminpanel.data.ConfigEntryData.Kind;
import com.mcadminpanel.data.ModFileState;
import com.mcadminpanel.modconfig.ConfigIntrospector;
import com.mcadminpanel.modconfig.ConfigIntrospector.ApplyResult;
import com.mcadminpanel.popular.ModDefinitions.EntryDef;
import com.mcadminpanel.popular.ModDefinitions.FileDef;
import com.mcadminpanel.popular.ModDefinitions.Format;
import com.mcadminpanel.popular.ModDefinitions.ModDef;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import net.minecraft.network.chat.Component;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.config.ConfigTracker;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.loading.FMLPaths;
import org.jetbrains.annotations.Nullable;

/**
 * Reads and writes the config files of popular mods (JSON, .properties, .ini, "key:value" text and TOML). Files are
 * edited in place: comments and unrelated lines of the line-based formats are kept, and JSON trees are rewritten
 * with only the changed value replaced. Used by the client for local files and by the server for its own files.
 */
public final class ModFileIO {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final Gson COMPACT = new GsonBuilder().disableHtmlEscaping().create();
    private static final Pattern INTEGER = Pattern.compile("-?\\d{1,18}");
    private static final Pattern DECIMAL = Pattern.compile("-?(\\d+\\.\\d*|\\.\\d+|\\d+)([eE][-+]?\\d+)?");
    private static final Pattern COLON_KEY = Pattern.compile("[A-Za-z0-9_]+");

    /** A value found in a file. {@code value} is a Boolean, Long, Double, String or List of Strings. */
    record Raw(List<String> path, Object value) {
    }

    private ModFileIO() {
    }

    public static Path configDir() {
        return FMLPaths.CONFIGDIR.get().toAbsolutePath().normalize();
    }

    /** The absolute path of a config-relative path, or null if it would leave the config folder. */
    @Nullable
    public static Path safePath(String relPath) {
        Path dir = configDir();
        Path p = dir.resolve(relPath).normalize();
        return p.startsWith(dir) && !p.equals(dir) ? p : null;
    }

    /** The first candidate path that exists on disk, or the first candidate if none does. */
    public static String resolve(FileDef file) {
        for (String candidate : file.paths()) {
            Path p = safePath(candidate);
            if (p != null && Files.isRegularFile(p)) return candidate;
        }
        return file.paths().get(0);
    }

    public static String installedVersion(String modId) {
        return ModList.get().getModContainerById(modId)
                .map(c -> c.getModInfo().getVersion().toString())
                .orElse("");
    }

    /** The installed version of the mod under any of its ids, or "" if it is not installed. */
    public static String installedVersion(ModDef mod) {
        for (String id : mod.ids()) {
            String v = installedVersion(id);
            if (!v.isEmpty()) return v;
        }
        return "";
    }

    /** The id the mod is installed under, or its main id. */
    public static String installedId(ModDef mod) {
        for (String id : mod.ids()) {
            if (ModList.get().isLoaded(id)) return id;
        }
        return mod.id();
    }

    // ------------------------------------------------------------------------------------------------ files

    private static final int MAX_DETECTED = 10;
    private static final long MAX_SIZE = 256 * 1024;
    private static final Set<String> EXTENSIONS = Set.of("json", "json5", "toml", "properties", "cfg", "ini", "txt");
    private static final Map<String, List<FileDef>> DETECTED = new ConcurrentHashMap<>();

    public static void clearCache() {
        DETECTED.clear();
    }

    /**
     * The mod's config files: the ones its definition names, or, if it names none, files in the config folder named
     * after the mod (e.g. {@code config/dynamic_fps.json}, {@code config/NoChatReports/*.json}). Files that Forge
     * manages are left out, because the Mod Configs tab already shows them.
     */
    public static List<FileDef> filesFor(ModDef mod) {
        if (!mod.files().isEmpty()) return mod.files();
        if (mod.library() || installedVersion(mod).isEmpty()) return List.of();
        return DETECTED.computeIfAbsent(mod.id(), id -> detect(mod));
    }

    @Nullable
    public static FileDef fileFor(ModDef mod, String relPath) {
        for (FileDef f : filesFor(mod)) {
            if (f.paths().contains(relPath)) return f;
        }
        return null;
    }

    static Set<String> nameTokens(ModDef mod) {
        Set<String> tokens = new HashSet<>();
        for (String id : mod.ids()) {
            String l = id.toLowerCase(Locale.ROOT);
            tokens.add(l);
            tokens.add(l.replace("_", ""));
            tokens.add(l.replace('_', '-'));
        }
        String slug = mod.slug().toLowerCase(Locale.ROOT);
        tokens.add(slug);
        tokens.add(slug.replace("-", ""));
        tokens.add(slug.replace('-', '_'));
        tokens.removeIf(t -> t.length() < 3);
        return tokens;
    }

    /** Suffixes that mods put after their id in config file names ("create-client.toml", "ncr_common.json"). */
    private static final Set<String> CONFIG_SUFFIXES = Set.of("client", "common", "server", "config", "configs",
            "options", "settings", "mixin", "mixins", "startup", "general", "main");

    /**
     * True if a file or folder in the config folder is named after the mod: exactly its id, or its id followed by a
     * usual suffix. Other names that only start with the id (e.g. "create_sa.toml" from another mod) do not count.
     */
    static boolean nameMatches(String fileName, boolean directory, Set<String> tokens) {
        String n = fileName.toLowerCase(Locale.ROOT);
        String stem = n;
        if (!directory) {
            int dot = n.lastIndexOf('.');
            if (dot > 0) stem = n.substring(0, dot);
        }
        for (String t : tokens) {
            if (stem.equals(t)) return true;
            if (directory || stem.length() <= t.length() + 1 || !stem.startsWith(t)) continue;
            char sep = stem.charAt(t.length());
            if ((sep == '-' || sep == '_' || sep == '.') && CONFIG_SUFFIXES.contains(stem.substring(t.length() + 1))) return true;
        }
        return false;
    }

    @Nullable
    private static Format formatOf(Path p) {
        String n = p.getFileName().toString().toLowerCase(Locale.ROOT);
        String ext = n.substring(n.lastIndexOf('.') + 1);
        if (!EXTENSIONS.contains(ext)) return null;
        return switch (ext) {
            case "json", "json5" -> Format.JSON;
            case "toml" -> Format.TOML;
            case "ini" -> Format.INI;
            case "txt" -> guessTextFormat(p);
            default -> Format.PROPERTIES;
        };
    }

    /** "key:value" text (like Xaero's) or "key=value". */
    private static Format guessTextFormat(Path p) {
        int colon = 0;
        int equals = 0;
        try {
            for (String line : Files.readAllLines(p, StandardCharsets.UTF_8)) {
                String t = line.strip();
                if (t.isEmpty() || t.startsWith("#")) continue;
                int c = t.indexOf(':');
                int e = t.indexOf('=');
                if (c > 0 && (e < 0 || c < e)) colon++;
                else if (e > 0) equals++;
            }
        } catch (IOException | RuntimeException ignored) {
            // unreadable: treat as properties, reading will report the problem
        }
        return colon > equals ? Format.COLON : Format.PROPERTIES;
    }

    private static String rel(Path dir, Path p) {
        return dir.relativize(p).toString().replace('\\', '/');
    }

    private static List<FileDef> detect(ModDef mod) {
        Path dir = configDir();
        Set<String> tokens = nameTokens(mod);
        Set<String> managed = managedFiles();
        List<Path> found = new ArrayList<>();
        try (Stream<Path> top = Files.list(dir)) {
            for (Path p : top.sorted().toList()) {
                boolean directory = Files.isDirectory(p);
                if (!nameMatches(p.getFileName().toString(), directory, tokens)) continue;
                if (directory) {
                    try (Stream<Path> inner = Files.walk(p, 2)) {
                        inner.filter(Files::isRegularFile).sorted().forEach(found::add);
                    }
                } else if (Files.isRegularFile(p)) {
                    found.add(p);
                }
            }
        } catch (IOException | RuntimeException e) {
            com.mcadminpanel.McAdminPanel.LOGGER.debug("Could not scan {}: {}", dir, e.toString());
        }
        List<FileDef> out = new ArrayList<>();
        for (Path p : found) {
            if (out.size() >= MAX_DETECTED) break;
            String rel = rel(dir, p);
            if (managed.contains(rel) || rel.contains(".mcadminpanel.tmp")) continue;
            Format f = formatOf(p);
            try {
                if (f == null || Files.size(p) > MAX_SIZE) continue;
            } catch (IOException e) {
                continue;
            }
            out.add(new FileDef(List.of(rel), f, true, null, null));
        }
        return List.copyOf(out);
    }

    private static Set<String> managedFiles() {
        Set<String> out = new HashSet<>();
        for (String k : ConfigTracker.INSTANCE.fileMap().keySet()) out.add(k.replace('\\', '/'));
        return out;
    }

    public static List<ModFileState> read(ModDef mod) {
        return read(mod, false);
    }

    /** Reads the mod's files; {@code serverOnly} skips files that only matter on the client. */
    public static List<ModFileState> read(ModDef mod, boolean serverOnly) {
        String version = installedVersion(mod);
        List<ModFileState> out = new ArrayList<>();
        for (FileDef f : version.isEmpty() ? mod.files() : filesFor(mod)) {
            if (serverOnly && !f.onServer()) continue;
            String rel = resolve(f);
            // Forge-managed files are shown with the mod's other NeoForge settings instead
            if (managedConfig(f, rel) != null) continue;
            out.add(version.isEmpty()
                    ? new ModFileState(mod.id(), rel, "", false, List.of())
                    : read(mod, f, version));
        }
        return out;
    }

    public static ModFileState read(ModDef mod, FileDef file, String version) {
        String rel = resolve(file);

        Path p = safePath(rel);
        boolean exists = p != null && Files.isRegularFile(p);
        List<Raw> raws = new ArrayList<>();
        if (exists) {
            try {
                raws = parse(file.format(), p);
            } catch (Exception e) {
                com.mcadminpanel.McAdminPanel.LOGGER.warn("Could not read {}: {}", p, e.toString());
                return new ModFileState(mod.id(), rel, version, true, List.of());
            }
        }

        List<ConfigEntryData> entries = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Raw r : raws) {
            if (file.format() == Format.COLON && !(r.value() instanceof Boolean || r.value() instanceof Number)) continue;
            if (!seen.add(String.join(".", r.path()))) continue;
            entries.add(entry(mod, rel, r.path(), r.value(), file.restart()));
        }
        // .properties files only list values that differ from the defaults, so defined keys may be missing
        if (file.format() == Format.PROPERTIES) {
            for (EntryDef def : mod.entries().values()) {
                if (def.defaultValue() == null || seen.contains(def.key())) continue;
                entries.add(entry(mod, rel, List.of(def.key()), infer(def.defaultValue()), file.restart()));
            }
            exists = exists || p != null;
        }
        return new ModFileState(mod.id(), rel, version, exists, entries);
    }

    @Nullable
    private static ModConfig managedConfig(FileDef file, String rel) {
        if (file.format() != Format.TOML) return null;
        ModConfig config = ConfigTracker.INSTANCE.fileMap().get(rel);
        return config != null && config.getSpec() instanceof ForgeConfigSpec ? config : null;
    }

    // ------------------------------------------------------------------------------------------------ apply

    public static ApplyResult apply(ModDef mod, String relPath, List<String> path, String text) {
        FileDef file = fileFor(mod, relPath);
        if (file == null) {
            return new ApplyResult(false, Component.translatable("mcadminpanel.config.error.not_found", relPath));
        }
        String version = installedVersion(mod);
        if (version.isEmpty()) {
            return new ApplyResult(false, Component.translatable("mcadminpanel.popular.error.not_installed", mod.id()));
        }
        if (!resolve(file).equals(relPath)) {
            return new ApplyResult(false, Component.translatable("mcadminpanel.config.error.not_found", relPath));
        }
        if (managedConfig(file, relPath) != null) {
            return ConfigIntrospector.apply(relPath, path, text, null);
        }
        ModFileState state = read(mod, file, version);
        ConfigEntryData entry = null;
        for (ConfigEntryData e : state.entries()) {
            if (e.path().equals(path)) entry = e;
        }
        String dotted = String.join(".", path);
        if (entry == null) {
            return new ApplyResult(false, Component.translatable("mcadminpanel.config.error.not_found", dotted));
        }
        if (!entry.editable()) {
            return new ApplyResult(false, Component.translatable("mcadminpanel.config.error.invalid", text));
        }
        if (hasNewline(text)) {
            return new ApplyResult(false, Component.translatable("mcadminpanel.config.error.invalid", text));
        }
        Object parsed;
        try {
            parsed = parse(entry, text);
        } catch (IllegalArgumentException e) {
            return new ApplyResult(false, Component.translatable("mcadminpanel.config.error.parse", text));
        }
        if (!inRange(entry, parsed)) {
            return new ApplyResult(false, Component.translatable("mcadminpanel.config.error.invalid", text));
        }
        Path p = safePath(relPath);
        if (p == null) {
            return new ApplyResult(false, Component.translatable("mcadminpanel.config.error.not_found", relPath));
        }
        try {
            write(file.format(), p, path, parsed);
        } catch (Exception e) {
            com.mcadminpanel.McAdminPanel.LOGGER.warn("Could not write {}: {}", p, e.toString());
            return new ApplyResult(false, Component.translatable("mcadminpanel.popular.error.write", relPath));
        }
        String key = file.reloadCommand() != null ? "mcadminpanel.popular.saved_reload"
                : file.restart() ? "mcadminpanel.popular.saved_restart" : "mcadminpanel.popular.saved";
        return new ApplyResult(true, Component.translatable(key, dotted, text(parsed)));
    }

    private static Object parse(ConfigEntryData e, String text) {
        String t = text.trim();
        return switch (e.kind()) {
            case BOOL -> {
                if (t.equalsIgnoreCase("true")) yield Boolean.TRUE;
                if (t.equalsIgnoreCase("false")) yield Boolean.FALSE;
                throw new IllegalArgumentException(t);
            }
            case INT, LONG -> {
                try {
                    yield Long.parseLong(t);
                } catch (NumberFormatException ex) {
                    throw new IllegalArgumentException(t);
                }
            }
            case DOUBLE -> {
                try {
                    double d = Double.parseDouble(t);
                    if (!Double.isFinite(d)) throw new IllegalArgumentException(t);
                    yield d;
                } catch (NumberFormatException ex) {
                    throw new IllegalArgumentException(t);
                }
            }
            case ENUM -> {
                for (String option : e.enumValues()) {
                    if (option.equalsIgnoreCase(t)) yield option;
                }
                throw new IllegalArgumentException(t);
            }
            case STRING -> text;
            case LIST -> {
                List<String> out = new ArrayList<>();
                for (String part : t.split(",")) {
                    if (!part.isBlank()) out.add(part.trim());
                }
                yield out;
            }
            default -> throw new IllegalArgumentException(t);
        };
    }

    private static boolean inRange(ConfigEntryData e, Object value) {
        if (!(value instanceof Number n)) return true;
        double d = n.doubleValue();
        if (e.kind() == Kind.INT && (d < Integer.MIN_VALUE || d > Integer.MAX_VALUE)) return false;
        try {
            if (!e.min().isEmpty() && d < Double.parseDouble(e.min())) return false;
            if (!e.max().isEmpty() && d > Double.parseDouble(e.max())) return false;
        } catch (NumberFormatException ignored) {
            // a bad range in a definition file should not block editing
        }
        return true;
    }

    // ------------------------------------------------------------------------------------------------ entries

    private static ConfigEntryData entry(ModDef mod, String rel, List<String> path, Object raw, boolean restart) {
        EntryDef def = mod.entry(path);
        Kind kind = kindOf(raw, def);
        String value = text(raw);
        String defaultValue = def != null && def.defaultValue() != null ? def.defaultValue() : value;
        List<String> options = List.of();
        if (kind == Kind.ENUM && def != null) {
            List<String> list = new ArrayList<>(def.options());
            boolean known = list.stream().anyMatch(o -> o.equalsIgnoreCase(value));
            if (!known && !value.isEmpty()) list.add(value);
            options = List.copyOf(list);
        }
        return new ConfigEntryData(mod.id(), rel, "FILE", List.copyOf(path), kind, canonical(value, options),
                canonical(defaultValue, options), def == null ? "" : def.min(), def == null ? "" : def.max(),
                options, "", "", restart ? "GAME" : "NONE", kind != Kind.OTHER);
    }

    private static String canonical(String value, List<String> options) {
        for (String o : options) {
            if (o.equalsIgnoreCase(value)) return o;
        }
        return value;
    }

    private static Kind kindOf(Object raw, @Nullable EntryDef def) {
        if (def != null && def.type() != null) return def.type();
        if (raw instanceof Boolean) return Kind.BOOL;
        if (raw instanceof Long l) return l >= Integer.MIN_VALUE && l <= Integer.MAX_VALUE ? Kind.INT : Kind.LONG;
        if (raw instanceof Double) return Kind.DOUBLE;
        if (raw instanceof String) return def != null && !def.options().isEmpty() ? Kind.ENUM : Kind.STRING;
        if (raw instanceof List<?>) return Kind.LIST;
        return Kind.OTHER;
    }

    private static Object infer(String s) {
        String t = s.trim();
        if (t.equalsIgnoreCase("true")) return Boolean.TRUE;
        if (t.equalsIgnoreCase("false")) return Boolean.FALSE;
        if (INTEGER.matcher(t).matches()) return Long.parseLong(t);
        if (DECIMAL.matcher(t).matches()) return Double.parseDouble(t);
        return s;
    }

    private static String text(Object value) {
        if (value instanceof List<?> list) {
            List<String> parts = new ArrayList<>();
            for (Object o : list) parts.add(String.valueOf(o));
            return String.join(", ", parts);
        }
        return String.valueOf(value);
    }

    // ------------------------------------------------------------------------------------------------ parsing

    static List<Raw> parse(Format format, Path p) throws IOException {
        List<Raw> out = new ArrayList<>();
        switch (format) {
            case JSON -> {
                JsonElement root = JsonParser.parseString(Files.readString(p, StandardCharsets.UTF_8));
                if (root.isJsonObject()) flattenJson(root.getAsJsonObject(), List.of(), out);
            }
            case TOML -> {
                try (CommentedFileConfig cfg = CommentedFileConfig.builder(p, TomlFormat.instance()).build()) {
                    cfg.load();
                    flattenToml(cfg, List.of(), out);
                }
            }
            default -> {
                String section = null;
                for (String line : Files.readAllLines(p, StandardCharsets.UTF_8)) {
                    String t = line.strip();
                    if (format == Format.INI && t.startsWith("[") && t.endsWith("]")) {
                        section = t.substring(1, t.length() - 1).strip();
                        continue;
                    }
                    Line l = splitLine(format, line);
                    if (l == null) continue;
                    List<String> path = format == Format.INI && section != null ? List.of(section, l.key) : List.of(l.key);
                    out.add(new Raw(path, infer(isJavaProperties(p) ? unescapeProperty(l.value) : l.value)));
                }
            }
        }
        return out;
    }

    private static void flattenJson(JsonObject o, List<String> prefix, List<Raw> out) {
        for (Map.Entry<String, JsonElement> e : o.entrySet()) {
            List<String> path = append(prefix, e.getKey());
            JsonElement v = e.getValue();
            if (v.isJsonObject()) {
                flattenJson(v.getAsJsonObject(), path, out);
            } else if (v.isJsonPrimitive()) {
                out.add(new Raw(path, primitive(v.getAsJsonPrimitive())));
            } else if (v.isJsonArray()) {
                List<String> list = new ArrayList<>();
                boolean simple = true;
                for (JsonElement el : v.getAsJsonArray()) {
                    if (!el.isJsonPrimitive()) {
                        simple = false;
                        break;
                    }
                    list.add(el.getAsString());
                }
                if (simple) out.add(new Raw(path, list));
            }
        }
    }

    private static Object primitive(JsonPrimitive p) {
        if (p.isBoolean()) return p.getAsBoolean();
        if (p.isNumber()) {
            String s = p.getAsString();
            return INTEGER.matcher(s).matches() ? (Object) Long.parseLong(s) : (Object) p.getAsDouble();
        }
        return p.getAsString();
    }

    private static void flattenToml(UnmodifiableConfig cfg, List<String> prefix, List<Raw> out) {
        for (Map.Entry<String, Object> e : cfg.valueMap().entrySet()) {
            List<String> path = append(prefix, e.getKey());
            Object v = e.getValue();
            if (v instanceof UnmodifiableConfig sub) {
                flattenToml(sub, path, out);
            } else if (v instanceof Boolean || v instanceof String) {
                out.add(new Raw(path, v));
            } else if (v instanceof Integer || v instanceof Long) {
                out.add(new Raw(path, ((Number) v).longValue()));
            } else if (v instanceof Number n) {
                out.add(new Raw(path, n.doubleValue()));
            } else if (v instanceof List<?> list) {
                List<String> strings = new ArrayList<>();
                boolean simple = true;
                for (Object o : list) {
                    if (o instanceof UnmodifiableConfig || o instanceof List<?>) {
                        simple = false;
                        break;
                    }
                    strings.add(String.valueOf(o));
                }
                if (simple) out.add(new Raw(path, strings));
            }
        }
    }

    private static List<String> append(List<String> prefix, String key) {
        List<String> path = new ArrayList<>(prefix);
        path.add(key);
        return List.copyOf(path);
    }

    /** One {@code key=value} line. {@code valueStart} is where the value begins in the original line. */
    private record Line(String key, String value, int valueStart) {
    }

    @Nullable
    private static Line splitLine(Format format, String line) {
        String t = line.strip();
        if (t.isEmpty() || t.startsWith("#") || t.startsWith("!") || t.startsWith(";")) return null;
        int sep = switch (format) {
            case PROPERTIES -> firstOf(line, '=', ':');
            case INI, TOML -> line.indexOf('=');
            case COLON -> line.indexOf(':');
            default -> -1;
        };
        if (sep <= 0) return null;
        String key = line.substring(0, sep).strip();
        if (key.isEmpty()) return null;
        int start = sep + 1;
        while (start < line.length() && Character.isWhitespace(line.charAt(start))) start++;
        String value = line.substring(start).strip();
        if (format == Format.COLON && (!COLON_KEY.matcher(key).matches() || value.indexOf(':') >= 0)) return null;
        return new Line(key, value, start);
    }

    private static int firstOf(String s, char a, char b) {
        int i = s.indexOf(a);
        int j = s.indexOf(b);
        if (i < 0) return j;
        if (j < 0) return i;
        return Math.min(i, j);
    }

    /** Real Java .properties files (read with {@code Properties.load}) use backslash escapes and ISO-8859-1. */
    static boolean isJavaProperties(Path p) {
        return p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".properties");
    }

    static String unescapeProperty(String s) {
        if (s.indexOf('\\') < 0) return s;
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c != '\\' || i + 1 >= s.length()) {
                out.append(c);
                continue;
            }
            char n = s.charAt(++i);
            switch (n) {
                case 't' -> out.append('\t');
                case 'n' -> out.append('\n');
                case 'r' -> out.append('\r');
                case 'f' -> out.append('\f');
                case 'u' -> {
                    if (i + 5 <= s.length()) {
                        try {
                            out.append((char) Integer.parseInt(s.substring(i + 1, i + 5), 16));
                            i += 4;
                        } catch (NumberFormatException e) {
                            out.append('u');
                        }
                    } else {
                        out.append('u');
                    }
                }
                default -> out.append(n);
            }
        }
        return out.toString();
    }

    static String escapeProperty(String s) {
        StringBuilder out = new StringBuilder(s.length() + 8);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '\\' -> out.append("\\\\");
                case '\t' -> out.append("\\t");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\f' -> out.append("\\f");
                default -> {
                    if (i == 0 && c == ' ') out.append("\\ ");
                    else if (c < 0x20 || c > 0x7e) out.append(String.format("\\u%04X", (int) c));
                    else out.append(c);
                }
            }
        }
        return out.toString();
    }

    /** Where a TOML value ends on its line, so a trailing "# comment" can be kept. */
    static int tomlValueEnd(String line, int start) {
        if (start >= line.length()) return line.length();
        char q = line.charAt(start);
        int i = start;
        if (q == '"' || q == '\'') {
            i++;
            while (i < line.length()) {
                char c = line.charAt(i);
                if (q == '"' && c == '\\') {
                    i += 2;
                    continue;
                }
                if (c == q) {
                    i++;
                    break;
                }
                i++;
            }
        }
        int hash = line.indexOf('#', i);
        if (hash < 0) return line.length();
        int end = hash;
        while (end > start && Character.isWhitespace(line.charAt(end - 1))) end--;
        return end;
    }

    // ------------------------------------------------------------------------------------------------ writing

    static boolean hasNewline(Object value) {
        if (value instanceof List<?> list) return list.stream().anyMatch(ModFileIO::hasNewline);
        String s = String.valueOf(value);
        return s.indexOf('\n') >= 0 || s.indexOf('\r') >= 0;
    }

    static void write(Format format, Path p, List<String> path, Object value) throws IOException {
        // 改行を含む値は、設定ファイルに行を足せてしまうので断る
        if (hasNewline(value)) throw new IOException("value contains a line break");
        if (Files.isRegularFile(p)) {
            Files.copy(p, p.resolveSibling(p.getFileName() + ".mcadminpanel.bak"), StandardCopyOption.REPLACE_EXISTING);
        }
        switch (format) {
            case JSON -> writeJson(p, path, value);
            case TOML -> writeToml(p, path, value);
            default -> writeLines(format, p, path,
                    isJavaProperties(p) ? escapeProperty(text(value)) : text(value), true);
        }
    }

    private static void writeJson(Path p, List<String> path, Object value) throws IOException {
        String original = Files.readString(p, StandardCharsets.UTF_8);
        JsonObject root = JsonParser.parseString(original).getAsJsonObject();
        JsonObject parent = root;
        for (int i = 0; i < path.size() - 1; i++) {
            JsonElement next = parent.get(path.get(i));
            if (next == null || !next.isJsonObject()) throw new IOException("missing " + path.get(i));
            parent = next.getAsJsonObject();
        }
        String key = path.get(path.size() - 1);
        JsonElement old = parent.get(key);
        JsonElement replacement = toJson(value, old);
        parent.add(key, replacement);
        // コメントや書式を残すため、変えた値の部分だけを置きかえる
        int[] span = JsonSpan.find(original, path);
        if (span == null) throw new IOException("missing " + key);
        String json = original.substring(span[0], span[1]).indexOf('\n') < 0
                ? COMPACT.toJson(replacement) : indent(GSON.toJson(replacement), original, span[0]);
        String updated = original.substring(0, span[0]) + json + original.substring(span[1]);
        // 書きかえ結果が意図どおりでなければ、何も書かない
        if (!GSON.toJson(JsonParser.parseString(updated)).equals(GSON.toJson(JsonParser.parseString(GSON.toJson(root))))) {
            throw new IOException("could not edit " + key + " in place");
        }
        writeAtomically(p, updated);
    }

    /** Indents the following lines of a multi-line value like the line it starts on. */
    private static String indent(String json, String original, int at) {
        int lineStart = original.lastIndexOf('\n', at) + 1;
        int i = lineStart;
        while (i < at && (original.charAt(i) == ' ' || original.charAt(i) == '\t')) i++;
        String newline = original.contains("\r\n") ? "\r\n" : "\n";
        return json.replace("\n", newline + original.substring(lineStart, i));
    }

    private static JsonElement toJson(Object value, @Nullable JsonElement old) {
        if (value instanceof Boolean b) return new JsonPrimitive(b);
        if (value instanceof Long l) return new JsonPrimitive(l);
        if (value instanceof Double d) {
            // keep whole numbers integral if the file stored them that way
            if (old != null && old.isJsonPrimitive() && old.getAsJsonPrimitive().isNumber()
                    && INTEGER.matcher(old.getAsString()).matches() && d == Math.rint(d)) {
                return new JsonPrimitive(d.longValue());
            }
            return new JsonPrimitive(d);
        }
        if (value instanceof List<?> list) {
            JsonPrimitive sample = old != null && old.isJsonArray() && !old.getAsJsonArray().isEmpty()
                    && old.getAsJsonArray().get(0).isJsonPrimitive() ? old.getAsJsonArray().get(0).getAsJsonPrimitive() : null;
            JsonArray arr = new JsonArray();
            for (Object o : list) {
                String s = String.valueOf(o);
                if (sample != null && sample.isNumber() && DECIMAL.matcher(s).matches()) {
                    arr.add(INTEGER.matcher(s).matches() ? new JsonPrimitive(Long.parseLong(s)) : new JsonPrimitive(Double.parseDouble(s)));
                } else if (sample != null && sample.isBoolean()) {
                    arr.add(Boolean.parseBoolean(s));
                } else {
                    arr.add(s);
                }
            }
            return arr;
        }
        return new JsonPrimitive(String.valueOf(value));
    }

    private static void writeToml(Path p, List<String> path, Object value) throws IOException {
        Object oldValue = null;
        for (Raw r : parse(Format.TOML, p)) {
            if (r.path().equals(path)) oldValue = r.value();
        }
        if (value instanceof Long l && oldValue instanceof Double) value = l.doubleValue();
        // simple values are replaced line by line so the file's comments survive
        if (value instanceof Boolean || value instanceof Number || value instanceof String) {
            String text = value instanceof String s ? GSON.toJson(s) : String.valueOf(value);
            if (writeLines(Format.TOML, p, path, text, false)) return;
        }
        try (CommentedFileConfig cfg = CommentedFileConfig.builder(p, TomlFormat.instance()).preserveInsertionOrder().build()) {
            cfg.load();
            Object old = cfg.get(path);
            Object converted = value;
            if (value instanceof Long l && old instanceof Integer) converted = l.intValue();
            else if (value instanceof Double d && old instanceof Float) converted = d.floatValue();
            cfg.set(path, converted);
            cfg.save();
        }
    }

    /** Replaces the value of a line; adds the line if missing and {@code append} is set. Returns false if nothing was written. */
    private static boolean writeLines(Format format, Path p, List<String> path, String value, boolean append) throws IOException {
        List<String> lines = Files.isRegularFile(p) ? new ArrayList<>(Files.readAllLines(p, StandardCharsets.UTF_8)) : new ArrayList<>();
        String key = path.get(path.size() - 1);
        boolean sections = format == Format.INI || format == Format.TOML;
        String wantedSection = sections && path.size() > 1 ? String.join(".", path.subList(0, path.size() - 1)) : null;
        String section = null;
        int sectionEnd = -1;
        boolean done = false;
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            String t = line.strip();
            if (sections && t.startsWith("[") && t.endsWith("]")) {
                section = t.substring(1, t.length() - 1).strip();
                continue;
            }
            if (Objects.equals(section, wantedSection) && !t.isEmpty()) sectionEnd = i;
            Line l = splitLine(format, line);
            if (l == null || !l.key.equals(key) || !Objects.equals(section, wantedSection)) continue;
            // a multi-line TOML string can't be replaced on one line; let the TOML writer handle it
            if (format == Format.TOML && (line.startsWith("\"\"\"", l.valueStart) || line.startsWith("'''", l.valueStart))) {
                return false;
            }
            int end = format == Format.TOML ? tomlValueEnd(line, l.valueStart) : line.length();
            lines.set(i, line.substring(0, l.valueStart) + value + line.substring(end));
            done = true;
            break;
        }
        if (!done && !append) return false;
        if (!done) {
            String newLine = switch (format) {
                case INI -> "\t" + key + " = " + value;
                case COLON -> key + ":" + value;
                default -> key + "=" + value;
            };
            if (format == Format.INI && wantedSection != null && sectionEnd < 0) {
                lines.add("");
                lines.add("[" + wantedSection + "]");
                lines.add(newLine);
            } else if (format == Format.INI && sectionEnd >= 0) {
                lines.add(sectionEnd + 1, newLine);
            } else {
                lines.add(newLine);
            }
        }
        Files.createDirectories(p.getParent());
        writeAtomically(p, String.join("\n", lines) + "\n");
        return true;
    }

    private static void writeAtomically(Path p, String content) throws IOException {
        Path tmp = p.resolveSibling(p.getFileName() + ".mcadminpanel.tmp");
        Files.writeString(tmp, content, StandardCharsets.UTF_8);
        try {
            Files.move(tmp, p, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(tmp, p, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
