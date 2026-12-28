package com.eeeeeeruki.claudeupdater.paper;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * The part that does not touch the server: reads index.json, compares versions, downloads jars and keeps the list
 * of jars to swap when the server stops (pending.tsv). The swap itself is done by {@link Apply} in a separate
 * process, because the server keeps its plugin jars open while it runs.
 */
public final class Updater {
    static final String DEFAULT_INDEX = "https://raw.githubusercontent.com/EeeeeeruKi/EC-mod/main/index.json";
    static final String LOADER = "paper";

    /** One plugin version in index.json. */
    public static final class Release {
        public String id;
        public String name;
        public String summary;
        public String version;
        public String url;
        public String fileName;
        public String sha256;
        public String changelog;
        public String released;
    }

    /** A plugin that is on the server, as far as the updater is concerned. */
    public record Installed(String id, String name, String version, Path jar) {
    }

    /** An update (installed != null) or a plugin that can be added (installed == null). */
    public record Offer(Release release, Installed installed) {
    }

    /** config/claudeupdater-paper.json in the server folder. */
    public static final class Config {
        public String indexUrl = DEFAULT_INDEX;
        public boolean checkOnStartup = true;
        public boolean notifyOps = true;
        public int timeoutSeconds = 20;
        /** /cupdate auto on: at startup, download every update by itself and restart the server to swap them. */
        public boolean autoUpdate = false;
        /**
         * How the server is started again after an automatic update:
         * "auto" = the restart-script in spigot.yml when it exists, otherwise "none",
         * "script" = always the restart-script, "stop" = only stop (a start loop or a server panel starts it again),
         * "none" = do not restart (the jars are swapped the next time the server is stopped).
         */
        public String restartMode = "auto";
        /** Seconds of warning for the players before the automatic restart. */
        public int restartDelaySeconds = 60;
        /** Plugin IDs whose updates are not announced at startup. */
        public List<String> ignored = new ArrayList<>();
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private final Path serverDir;
    private final Path pluginsDir;
    private final Path workDir;
    private final String mcVersion;
    private final String userAgent;
    final Config config;
    /** Every mod ID in the library (index.json), from the last check. */
    private volatile Set<String> knownIds = new HashSet<>();
    private final HttpClient http;

    Updater(Path serverDir, Path pluginsDir, Path workDir, String mcVersion, String selfVersion) throws IOException {
        this.serverDir = serverDir;
        this.pluginsDir = pluginsDir;
        this.workDir = workDir;
        this.mcVersion = mcVersion;
        this.userAgent = "ClaudeUpdater-Paper/" + selfVersion;
        this.config = loadConfig();
        this.http = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NORMAL)
                .connectTimeout(Duration.ofSeconds(config.timeoutSeconds))
                .build();
    }

    // ---- config -----------------------------------------------------------------------------------

    Path configFile() {
        return serverDir.resolve("config").resolve("claudeupdater-paper.json");
    }

    private Config loadConfig() throws IOException {
        Path f = configFile();
        Config c = null;
        if (Files.isRegularFile(f)) {
            try {
                c = GSON.fromJson(Files.readString(f, StandardCharsets.UTF_8), Config.class);
            } catch (Exception e) {
                c = null;
            }
        }
        if (c == null) c = new Config();
        if (c.indexUrl == null || c.indexUrl.isBlank()) c.indexUrl = DEFAULT_INDEX;
        if (c.ignored == null) c.ignored = new ArrayList<>();
        if (c.timeoutSeconds <= 0) c.timeoutSeconds = 20;
        if (c.restartMode == null || c.restartMode.isBlank()) c.restartMode = "auto";
        if (c.restartDelaySeconds < 0) c.restartDelaySeconds = 0;
        Files.createDirectories(f.getParent());
        Files.writeString(f, GSON.toJson(c), StandardCharsets.UTF_8); // writes new settings with their defaults
        return c;
    }

    void saveConfig() throws IOException {
        Files.writeString(configFile(), GSON.toJson(config), StandardCharsets.UTF_8);
    }

    // ---- index.json -------------------------------------------------------------------------------

    /** The newest Paper release of every plugin in the library that fits this server version, by plugin ID. */
    Map<String, Release> fetchIndex() throws IOException, InterruptedException {
        return newest(fetchAll());
    }

    static Map<String, Release> newest(Map<String, List<Release>> all) {
        Map<String, Release> out = new LinkedHashMap<>();
        for (Map.Entry<String, List<Release>> e : all.entrySet()) out.put(e.getKey(), e.getValue().get(0));
        return out;
    }

    /** Every Paper release that fits this server version, by plugin ID, newest first (old versions too). */
    Map<String, List<Release>> fetchAll() throws IOException, InterruptedException {
        String body = getText(config.indexUrl);
        JsonObject mods = JsonParser.parseString(body).getAsJsonObject().getAsJsonObject("mods");
        Set<String> ids = new HashSet<>();
        for (String k : mods.keySet()) ids.add(k.toLowerCase(Locale.ROOT));
        knownIds = ids;
        Map<String, List<Release>> out = new LinkedHashMap<>();
        for (Map.Entry<String, JsonElement> e : mods.entrySet()) {
            JsonObject mod = e.getValue().getAsJsonObject();
            String id = e.getKey().toLowerCase(Locale.ROOT);
            JsonArray versions = mod.has("versions") ? mod.getAsJsonArray("versions") : new JsonArray();
            List<Release> list = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            for (JsonElement ve : versions) {
                JsonObject v = ve.getAsJsonObject();
                if (!LOADER.equalsIgnoreCase(str(v, "loader"))) continue;
                if (!fits(str(v, "mc"))) continue;
                Release r = new Release();
                r.id = id;
                r.name = mod.has("name") ? mod.get("name").getAsString() : e.getKey();
                r.summary = str(mod, "summary");
                r.version = str(v, "version");
                r.url = str(v, "url");
                r.fileName = str(v, "fileName");
                r.sha256 = str(v, "sha256");
                r.changelog = str(v, "changelog");
                r.released = str(v, "released");
                if (r.version == null || r.url == null || !seen.add(r.version)) continue;
                if (r.fileName == null) r.fileName = r.url.substring(r.url.lastIndexOf('/') + 1);
                list.add(r);
            }
            if (list.isEmpty()) continue;
            list.sort((x, y) -> Versions.compare(y.version, x.version));
            out.put(id, list);
        }
        return out;
    }

    /**
     * The library ID of an installed plugin: its name, or (when the library has no such ID, like "minEcraft-twEEk")
     * the part of its main class package that is one, like com.eeeeeeruki.minecrafttweak.paper.
     */
    String libraryId(String pluginName, String mainClass) {
        String id = pluginName.toLowerCase(Locale.ROOT);
        Set<String> known = knownIds;
        if (known.contains(id) || !mainClass.startsWith("com.eeeeeeruki.")) return id;
        for (String part : mainClass.toLowerCase(Locale.ROOT).split("\\.")) if (known.contains(part)) return part;
        return id;
    }

    /** "26.4" matches this server; "*" or a range like "26.1-26.4" too. */
    private boolean fits(String mc) {
        if (mc == null) return false;
        mc = mc.trim();
        if (mc.equals("*") || mc.equals(mcVersion)) return true;
        int dash = mc.indexOf('-');
        if (dash > 0) {
            String lo = mc.substring(0, dash).trim();
            String hi = mc.substring(dash + 1).trim();
            return Versions.compare(mcVersion, lo) >= 0 && (hi.isEmpty() || Versions.compare(mcVersion, hi) <= 0);
        }
        return false;
    }

    private static String str(JsonObject o, String k) {
        return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsString() : null;
    }

    /** Updates for the installed plugins (also the ones that are ignored at startup). */
    List<Offer> updates(List<Installed> installed, Map<String, Release> index) {
        List<Offer> out = new ArrayList<>();
        Set<String> pending = pendingIds();
        for (Installed p : installed) {
            Release r = index.get(p.id());
            if (r == null) continue;
            if (Versions.compare(r.version, p.version()) <= 0) continue;
            if (pending.contains(p.id()) && r.version.equals(pendingVersion(p.id()))) continue; // already downloaded
            out.add(new Offer(r, p));
        }
        return out;
    }

    /** Plugins in the library (for this server version) that are not on the server yet. */
    List<Offer> installable(List<Installed> installed, Map<String, Release> index) {
        Set<String> have = new HashSet<>();
        for (Installed p : installed) have.add(p.id());
        List<Offer> out = new ArrayList<>();
        for (Release r : index.values()) {
            if (have.contains(r.id)) continue;
            if (Files.exists(pluginsDir.resolve(r.fileName))) continue; // added earlier, loads after a restart
            out.add(new Offer(r, null));
        }
        return out;
    }

    // ---- downloads --------------------------------------------------------------------------------

    /**
     * Downloads an update into the work folder and puts it on the list for the swap at shutdown, or (a new
     * plugin) straight into the plugins folder, where it loads at the next start.
     *
     * @return the downloaded jar
     */
    Path download(Offer o) throws IOException, InterruptedException {
        Release r = o.release();
        Path tmp = workDir.resolve("downloads").resolve(r.fileName + ".part");
        Files.createDirectories(tmp.getParent());
        HttpRequest req = HttpRequest.newBuilder(URI.create(r.url)).timeout(Duration.ofMinutes(5))
                .header("User-Agent", userAgent).GET().build();
        HttpResponse<InputStream> res = http.send(req, HttpResponse.BodyHandlers.ofInputStream());
        if (res.statusCode() != 200) {
            res.body().close();
            throw new IOException("HTTP " + res.statusCode());
        }
        MessageDigest md;
        try {
            md = MessageDigest.getInstance("SHA-256");
        } catch (Exception e) {
            throw new IOException(e);
        }
        try (InputStream in = res.body(); OutputStream out = Files.newOutputStream(tmp)) {
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) {
                md.update(buf, 0, n);
                out.write(buf, 0, n);
            }
        }
        if (r.sha256 != null && !r.sha256.isBlank()) {
            String got = hex(md.digest());
            if (!got.equalsIgnoreCase(r.sha256.trim())) {
                Files.deleteIfExists(tmp);
                throw new IOException("SHA-256 does not match (damaged download)");
            }
        }
        if (o.installed() == null) {
            Path dst = pluginsDir.resolve(r.fileName);
            Files.move(tmp, dst, StandardCopyOption.REPLACE_EXISTING);
            return dst;
        }
        Path staged = workDir.resolve("pending").resolve(r.fileName);
        Files.createDirectories(staged.getParent());
        Files.move(tmp, staged, StandardCopyOption.REPLACE_EXISTING);
        addPending(o.installed().id(), r.version, o.installed().jar(), staged, pluginsDir.resolve(r.fileName));
        return staged;
    }

    private String getText(String url) throws IOException, InterruptedException {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(config.timeoutSeconds))
                .header("User-Agent", userAgent).header("Cache-Control", "no-cache").GET().build();
        HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (res.statusCode() != 200) throw new IOException("HTTP " + res.statusCode() + ": " + url);
        return res.body();
    }

    private static String hex(byte[] b) {
        StringBuilder sb = new StringBuilder();
        for (byte x : b) sb.append(String.format("%02x", x));
        return sb.toString();
    }

    // ---- the swap list (pending.tsv) ---------------------------------------------------------------

    /** One line per swap, tab separated (plain text, so the helper needs no JSON library). */
    Path pendingFile() {
        return workDir.resolve("pending.tsv");
    }


    synchronized List<Apply.Op> readPending() {
        return Apply.read(pendingFile());
    }

    synchronized void writePending(List<Apply.Op> ops) throws IOException {
        Apply.write(pendingFile(), ops);
    }

    private synchronized void addPending(String id, String version, Path oldJar, Path staged, Path target) throws IOException {
        List<Apply.Op> ops = readPending();
        Apply.Op old = null;
        for (Apply.Op op : ops) if (op.id.equals(id)) old = op;
        if (old != null) {
            ops.remove(old);
            if (!old.from.equals(staged.toString())) Files.deleteIfExists(Path.of(old.from)); // a newer one replaces it
        }
        Apply.Op op = new Apply.Op();
        op.id = id;
        op.version = version;
        op.remove = oldJar.toString();
        op.from = staged.toString();
        op.to = target.toString();
        ops.add(op);
        writePending(ops);
    }

    Set<String> pendingIds() {
        Set<String> s = new HashSet<>();
        for (Apply.Op op : readPending()) s.add(op.id);
        return s;
    }

    private String pendingVersion(String id) {
        for (Apply.Op op : readPending()) if (op.id.equals(id)) return op.version;
        return null;
    }

    /** Cancels the waiting swap of one plugin. */
    synchronized void cancelOne(String id) throws IOException {
        List<Apply.Op> ops = readPending();
        List<Apply.Op> keep = new ArrayList<>();
        for (Apply.Op op : ops) {
            if (op.id.equals(id)) Files.deleteIfExists(Path.of(op.from));
            else keep.add(op);
        }
        writePending(keep);
    }

    /** Cancels every swap that has not happened yet. */
    int cancelPending() throws IOException {
        List<Apply.Op> ops = readPending();
        for (Apply.Op op : ops) Files.deleteIfExists(Path.of(op.from));
        writePending(new ArrayList<>());
        return ops.size();
    }

    // ---- dependencies -----------------------------------------------------------------------------

    /** Plugin names a jar needs to load (plugin.yml "depend", paper-plugin.yml required server dependencies). */
    static List<String> requiredPlugins(Path jar) {
        List<String> out = new ArrayList<>();
        try (ZipFile z = new ZipFile(jar.toFile())) {
            ZipEntry e = z.getEntry("paper-plugin.yml");
            if (e != null) {
                YamlConfiguration y = yaml(z, e);
                ConfigurationSection server = y.getConfigurationSection("dependencies.server");
                if (server != null) {
                    for (String name : server.getKeys(false)) {
                        if (server.getBoolean(name + ".required", true) && !out.contains(name)) out.add(name);
                    }
                }
            }
            e = z.getEntry("plugin.yml");
            if (e != null) {
                for (String d : yaml(z, e).getStringList("depend")) if (!out.contains(d)) out.add(d);
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    /** The plugin name in a jar's paper-plugin.yml or plugin.yml. */
    static String pluginName(Path jar) {
        try (ZipFile z = new ZipFile(jar.toFile())) {
            for (String f : new String[]{"paper-plugin.yml", "plugin.yml"}) {
                ZipEntry e = z.getEntry(f);
                if (e != null) {
                    String n = yaml(z, e).getString("name");
                    if (n != null) return n;
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private static YamlConfiguration yaml(ZipFile z, ZipEntry e) throws IOException {
        try (java.io.Reader r = new java.io.InputStreamReader(z.getInputStream(e), StandardCharsets.UTF_8)) {
            return YamlConfiguration.loadConfiguration(r);
        }
    }

    static String modrinthSearch(String name) {
        return "https://modrinth.com/plugins?q=" + URLEncoder.encode(name, StandardCharsets.UTF_8);
    }

    /** spigot.yml "settings.restart-script" (./start.sh by default), when that file exists. */
    Path restartScript() {
        String script = "./start.sh";
        Path yml = serverDir.resolve("spigot.yml");
        if (Files.isRegularFile(yml)) {
            script = YamlConfiguration.loadConfiguration(yml.toFile()).getString("settings.restart-script", script);
        }
        if (script == null || script.isBlank()) return null;
        Path p = serverDir.resolve(script).normalize();
        return Files.isRegularFile(p) ? p : null;
    }

    Path serverDir() {
        return serverDir;
    }

    Path workDir() {
        return workDir;
    }
}
