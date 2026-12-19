//#file-if STREAMER
package com.eeeeeeruki.minecrafttweak.client.streamer;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;
import com.eeeeeeruki.minecrafttweak.client.FeatureDetailScreen;
import com.eeeeeeruki.minecrafttweak.feature.client.StreamerModeFeature;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerList;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.FormattedCharSink;

import java.io.InputStream;
import java.io.Reader;
import java.io.Writer;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * 配信者モードの中身（クライアントだけ）。
 *
 * 名前と IP: 画面に文字を描くところ（Font）で、ほかのプレイヤーの本当の名前を決めた名前に、サーバーのアドレスを「(非表示)」に置きかえる。
 * スキン: PlayerInfo からスキンを読むところで、決めたスキン（config/minecrafttweak/skins/ の画像か初期スキン）にする。
 * プレイヤーごとの名前とスキンは UUID ごとに config/minecrafttweak/streamer_players.json に残す。
 */
public final class StreamerMode {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Random RANDOM = new Random();
    private static final int CACHE_LIMIT = 2048;

    /** 管理画面で「本当の名前を見る」にしている間は置きかえない。 */
    public static boolean reveal;

    private static final Map<UUID, Entry> ENTRIES = new LinkedHashMap<>();
    private static int next = 1;
    private static boolean loaded;
    private static boolean dirty;

    private static Word[] words = new Word[0];
    private static long lastRefresh;
    private static long lastServerListLoad;
    private static final List<String> savedServers = new ArrayList<>();

    private static final Map<FormattedCharSequence, FormattedCharSequence> SEQ_CACHE = new WeakHashMap<>();
    private static final Map<String, String> STR_CACHE = new HashMap<>();

    // スキンの候補
    private static List<String> pool;
    private static long lastPoolScan;
    private static final Map<String, Choice> CHOICES = new HashMap<>();
    private static final Set<String> BROKEN = new HashSet<>();
    private static int textureCounter;

    private StreamerMode() {
    }

    /** 1人分の置きかえ（保存するもの）。 */
    public static final class Entry {
        public String real;
        public String name;
        public String skin;
    }

    private record Word(String from, String to) {
    }

    /** 置きかえ先のスキン（テクスチャと腕の太さ）。 */
    public record Choice(ResourceLocation texture, boolean slim) {
    }

    public static void init(StreamerModeFeature feature) {
        feature.onDisable(StreamerMode::release);
        FeatureDetailScreen.EXTRA.put(feature.id(), StreamerScreen::new);
    }

    private static boolean active() {
        return !reveal && StreamerModeFeature.on();
    }

    // ---------------------------------------------------------------- 文字

    /** Font が描く文字（§ の色コード入り）を置きかえる。 */
    public static String filter(String s) {
        if (s == null || s.isEmpty() || !active()) {
            return s;
        }
        Word[] ws = words();
        if (ws.length == 0) {
            return s;
        }
        synchronized (STR_CACHE) {
            String cached = STR_CACHE.get(s);
            if (cached != null) {
                return cached;
            }
        }
        String out = replace(s, ws);
        String result = out == null ? s : out;
        synchronized (STR_CACHE) {
            if (STR_CACHE.size() > CACHE_LIMIT) {
                STR_CACHE.clear();
            }
            STR_CACHE.put(s, result);
        }
        return result;
    }

    /** Font が描く文字の並び（色や太字の情報つき）を置きかえる。 */
    public static FormattedCharSequence filter(FormattedCharSequence seq) {
        if (seq == null || !active()) {
            return seq;
        }
        Word[] ws = words();
        if (ws.length == 0) {
            return seq;
        }
        synchronized (SEQ_CACHE) {
            FormattedCharSequence cached = SEQ_CACHE.get(seq);
            if (cached != null) {
                return cached;
            }
        }
        FormattedCharSequence result = replaceSeq(seq, ws);
        synchronized (SEQ_CACHE) {
            if (SEQ_CACHE.size() > CACHE_LIMIT) {
                SEQ_CACHE.clear();
            }
            SEQ_CACHE.put(seq, result);
        }
        return result;
    }

    /** 幅を測るとき用（置きかえる必要がなければ null）。 */
    public static FormattedCharSequence filterForWidth(FormattedText text) {
        if (text == null || !active()) {
            return null;
        }
        Word[] ws = words();
        if (ws.length == 0) {
            return null;
        }
        Collector c = new Collector();
        text.visit((style, part) -> {
            for (int i = 0; i < part.length(); ) {
                int cp = part.codePointAt(i);
                c.accept(i, style, cp);
                i += Character.charCount(cp);
            }
            return Optional.empty();
        }, Style.EMPTY);
        return rebuild(c, ws);
    }

    private static FormattedCharSequence replaceSeq(FormattedCharSequence seq, Word[] ws) {
        Collector c = new Collector();
        seq.accept(c);
        FormattedCharSequence out = rebuild(c, ws);
        return out == null ? seq : out;
    }

    /** 集めた文字を置きかえて、新しい並びにする（置きかえがなければ null）。 */
    private static FormattedCharSequence rebuild(Collector c, Word[] ws) {
        String s = c.text.toString();
        List<int[]> hits = find(s, ws);
        if (hits.isEmpty()) {
            return null;
        }
        StringBuilder out = new StringBuilder(s.length() + 16);
        List<Style> styles = new ArrayList<>(s.length() + 16);
        int last = 0;
        for (int[] hit : hits) {
            for (int i = last; i < hit[0]; i++) {
                out.append(s.charAt(i));
                styles.add(c.styles.get(i));
            }
            Style style = c.styles.get(hit[0]);
            String to = ws[hit[2]].to();
            for (int i = 0; i < to.length(); i++) {
                out.append(to.charAt(i));
                styles.add(style);
            }
            last = hit[1];
        }
        for (int i = last; i < s.length(); i++) {
            out.append(s.charAt(i));
            styles.add(c.styles.get(i));
        }
        String text = out.toString();
        Style[] st = styles.toArray(new Style[0]);
        return sink -> {
            for (int i = 0; i < text.length(); ) {
                int cp = text.codePointAt(i);
                if (!sink.accept(i, st[i], cp)) {
                    return false;
                }
                i += Character.charCount(cp);
            }
            return true;
        };
    }

    private static final class Collector implements FormattedCharSink {
        final StringBuilder text = new StringBuilder();
        final List<Style> styles = new ArrayList<>();

        @Override
        public boolean accept(int index, Style style, int codePoint) {
            text.appendCodePoint(codePoint);
            for (int i = Character.charCount(codePoint); i > 0; i--) {
                styles.add(style);
            }
            return true;
        }
    }

    private static String replace(String s, Word[] ws) {
        List<int[]> hits = find(s, ws);
        if (hits.isEmpty()) {
            return null;
        }
        StringBuilder out = new StringBuilder(s.length() + 16);
        int last = 0;
        for (int[] hit : hits) {
            out.append(s, last, hit[0]).append(ws[hit[2]].to());
            last = hit[1];
        }
        return out.append(s, last, s.length()).toString();
    }

    /** 名前や IP が出てくる場所（始まり・終わり・どの言葉か）。前後が英数字や _ の所は別の言葉なので置きかえない。 */
    private static List<int[]> find(String s, Word[] ws) {
        List<int[]> hits = null;
        int n = s.length();
        int i = 0;
        while (i < n) {
            int found = -1;
            if (startsWord(s, i)) {
                for (int w = 0; w < ws.length; w++) {
                    String from = ws[w].from();
                    int len = from.length();
                    if (i + len <= n && s.regionMatches(true, i, from, 0, len) && (i + len == n || !wordChar(s.charAt(i + len)))) {
                        found = w;
                        break;
                    }
                }
            }
            if (found >= 0) {
                if (hits == null) {
                    hits = new ArrayList<>(2);
                }
                int len = ws[found].from().length();
                hits.add(new int[]{i, i + len, found});
                i += len;
            } else {
                i++;
            }
        }
        return hits == null ? Collections.emptyList() : hits;
    }

    private static boolean startsWord(String s, int i) {
        if (i == 0) {
            return true;
        }
        if (i >= 2 && s.charAt(i - 2) == '§') {
            return true; // 「§a名前」のような色コードの直後
        }
        return !wordChar(s.charAt(i - 1));
    }

    private static boolean wordChar(char c) {
        return c == '_' || (c >= '0' && c <= '9') || (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z');
    }

    private static synchronized Word[] words() {
        long now = System.currentTimeMillis();
        if (now - lastRefresh >= 1000) {
            lastRefresh = now;
            try {
                refresh();
            } catch (RuntimeException e) {
                MinecraftTweak.LOGGER.debug("minEcraft twEEk: streamer mode refresh failed", e);
            }
        }
        return words;
    }

    /** 今いるプレイヤーを見て、置きかえる言葉を作り直す（1秒に1回まで）。 */
    private static void refresh() {
        Minecraft mc = Minecraft.getInstance();
        load();
        boolean replaceNames = StreamerModeFeature.option(StreamerModeFeature.INSTANCE.names);
        boolean keepOwn = StreamerModeFeature.option(StreamerModeFeature.INSTANCE.keepOwnName);
        String self = mc.getUser().getName();
        ClientPacketListener connection = mc.getConnection();
        if (connection != null) {
            for (PlayerInfo info : connection.getOnlinePlayers()) {
                GameProfile profile = info.getProfile();
                if (profile == null || profile.getId() == null || profile.getName() == null) {
                    continue;
                }
                if (profile.getName().equalsIgnoreCase(self) && keepOwn) {
                    continue;
                }
                entry(profile);
            }
        }
        List<Word> list = new ArrayList<>();
        if (replaceNames) {
            for (Entry e : ENTRIES.values()) {
                if (e.real == null || e.real.isEmpty() || e.name == null || e.name.isEmpty() || e.real.equals(e.name)) {
                    continue;
                }
                if (keepOwn && e.real.equalsIgnoreCase(self)) {
                    continue;
                }
                list.add(new Word(e.real, e.name));
            }
        }
        if (StreamerModeFeature.option(StreamerModeFeature.INSTANCE.hideIp)) {
            String hidden = I18n.get("minecrafttweak.streamer.hidden_ip");
            for (String address : addresses(mc, connection)) {
                list.add(new Word(address, hidden));
            }
        }
        list.sort((a, b) -> Integer.compare(b.from().length(), a.from().length()));
        Word[] fresh = list.toArray(new Word[0]);
        if (!java.util.Arrays.equals(fresh, words)) {
            words = fresh;
            clearCaches();
        }
        if (dirty) {
            save();
        }
    }

    /** 隠すアドレス（今のサーバー・保存したサーバー・最後に直接接続したアドレス・接続先の数字の IP）。 */
    private static Set<String> addresses(Minecraft mc, ClientPacketListener connection) {
        Set<String> out = new HashSet<>();
        ServerData current = mc.getCurrentServer();
        if (current != null) {
            addAddress(out, current.ip);
        }
        addAddress(out, mc.options.lastMpIp);
        long now = System.currentTimeMillis();
        if (now - lastServerListLoad > 30000) {
            lastServerListLoad = now;
            savedServers.clear();
            try {
                ServerList servers = new ServerList(mc);
                servers.load();
                for (int i = 0; i < servers.size(); i++) {
                    savedServers.add(servers.get(i).ip);
                }
            } catch (RuntimeException e) {
                // 読めなければ今回は使わない
            }
        }
        for (String ip : savedServers) {
            addAddress(out, ip);
        }
        if (connection != null) {
            try {
                SocketAddress remote = connection.getConnection().getRemoteAddress();
                if (remote instanceof InetSocketAddress inet && inet.getAddress() != null && !inet.getAddress().isLoopbackAddress()) {
                    addAddress(out, inet.getAddress().getHostAddress());
                    addAddress(out, inet.getHostString());
                }
            } catch (RuntimeException e) {
                // 接続中でなければ無視
            }
        }
        return out;
    }

    private static void addAddress(Set<String> out, String address) {
        if (address == null) {
            return;
        }
        String a = address.trim();
        if (a.length() < 3 || a.equalsIgnoreCase("localhost") || a.startsWith("127.")) {
            return;
        }
        out.add(a);
        int colon = a.lastIndexOf(':');
        if (colon > 0 && a.indexOf(':') == colon) {
            String host = a.substring(0, colon);
            if (host.length() >= 3) {
                out.add(host);
            }
        }
    }

    private static void clearCaches() {
        synchronized (SEQ_CACHE) {
            SEQ_CACHE.clear();
        }
        synchronized (STR_CACHE) {
            STR_CACHE.clear();
        }
    }

    /** 管理画面で変えたあとなど、すぐに作り直す。 */
    public static synchronized void changed() {
        dirty = true;
        lastRefresh = 0;
        clearCaches();
    }

    // ---------------------------------------------------------------- プレイヤーごとの設定

    /** その人の置きかえ（はじめて見た人なら名前とスキンを決めて残す）。 */
    public static synchronized Entry entry(GameProfile profile) {
        load();
        Entry e = ENTRIES.get(profile.getId());
        if (e == null) {
            e = new Entry();
            e.real = profile.getName();
            e.name = newName();
            e.skin = randomSkin(null);
            ENTRIES.put(profile.getId(), e);
            dirty = true;
        } else if (profile.getName() != null && !profile.getName().equals(e.real)) {
            e.real = profile.getName(); // 名前を変えた人
            dirty = true;
            lastRefresh = 0;
        }
        return e;
    }

    /** 保存してあるプレイヤー（管理画面用）。 */
    public static synchronized Map<UUID, Entry> entries() {
        load();
        return ENTRIES;
    }

    public static synchronized void remove(UUID id) {
        if (ENTRIES.remove(id) != null) {
            changed();
        }
    }

    private static String newName() {
        String format = StreamerModeFeature.format();
        int n = next++;
        if (format == null || format.isBlank()) {
            return I18n.get("minecrafttweak.streamer.default_name", n);
        }
        return format.contains("{n}") ? format.replace("{n}", Integer.toString(n)) : format + n;
    }

    // ---------------------------------------------------------------- スキン

    /** 自分以外で、スキンを置きかえる相手なら置きかえ先（そうでなければ null）。 */
    public static Choice skinFor(GameProfile profile) {
        if (profile == null || profile.getId() == null || !active()
                || !StreamerModeFeature.option(StreamerModeFeature.INSTANCE.skins)) {
            return null;
        }
        Minecraft mc = Minecraft.getInstance();
        if (profile.getName() != null && profile.getName().equalsIgnoreCase(mc.getUser().getName())) {
            return null;
        }
        Entry e = entry(profile);
        Choice choice = choice(e.skin);
        if (choice == null) {
            synchronized (StreamerMode.class) {
                String again = randomSkin(e.skin);
                if (again != null && !again.equals(e.skin)) {
                    e.skin = again;
                    dirty = true;
                    choice = choice(again);
                }
            }
        }
        return choice;
    }

    /** サーバーのアドレスの入力欄を「*」で隠す（入力はそのままできる）。 */
    public static void maskAddress(net.minecraft.client.gui.components.EditBox box) {
        if (box != null && StreamerModeFeature.option(StreamerModeFeature.INSTANCE.hideIp)) {
            box.setFormatter((text, offset) -> FormattedCharSequence.forward("*".repeat(text.length()), Style.EMPTY));
        }
    }

    public static boolean hideCapes() {
        return StreamerModeFeature.option(StreamerModeFeature.INSTANCE.hideCapes);
    }

    /** スキンの候補（初期スキンと skins フォルダの画像）。 */
    public static synchronized List<String> pool() {
        long now = System.currentTimeMillis();
        if (pool == null || now - lastPoolScan > 10000) {
            lastPoolScan = now;
            List<String> list = new ArrayList<>();
            if (StreamerModeFeature.INSTANCE == null || StreamerModeFeature.INSTANCE.defaultSkins == null
                    || Boolean.TRUE.equals(safe(StreamerModeFeature.INSTANCE.defaultSkins))) {
                list.addAll(defaultSkins());
            }
            list.addAll(fileSkins());
            pool = list;
        }
        return pool;
    }

    private static Boolean safe(com.eeeeeeruki.minecrafttweak.platform.ModConfigSpec.BooleanValue v) {
        try {
            return v.get();
        } catch (Exception e) {
            return Boolean.TRUE;
        }
    }

    /** 管理画面を開いたときなど、フォルダを読み直す。 */
    public static synchronized void rescan() {
        lastPoolScan = 0;
        BROKEN.clear();
    }

    private static List<String> defaultSkins() {
        List<String> list = new ArrayList<>();
//#if MC>=11904
        String[] names = {"steve", "alex", "ari", "efe", "kai", "makena", "noor", "sunny", "zuri"};
        for (String name : names) {
            list.add("default:wide/" + name);
            list.add("default:slim/" + name);
        }
//#else
        list.add("default:wide/steve");
        list.add("default:slim/alex");
//#endif
        return list;
    }

    private static List<String> fileSkins() {
        List<String> list = new ArrayList<>();
        Path dir = skinsDir();
        try {
            Files.createDirectories(dir);
            try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir, "*.png")) {
                for (Path p : stream) {
                    list.add("file:" + p.getFileName().toString());
                }
            }
        } catch (Exception e) {
            MinecraftTweak.LOGGER.debug("minEcraft twEEk: could not read the skins folder", e);
        }
        Collections.sort(list);
        return list;
    }

    public static Path skinsDir() {
        return configDir().resolve("skins");
    }

    private static String randomSkin(String except) {
        List<String> candidates = new ArrayList<>(pool());
        candidates.removeAll(BROKEN);
        if (except != null && candidates.size() > 1) {
            candidates.remove(except);
        }
        if (candidates.isEmpty()) {
            return except;
        }
        return candidates.get(RANDOM.nextInt(candidates.size()));
    }

    /** スキンの名前（「初期スキン: Steve（細い腕）」や画像のファイル名）。 */
    public static String label(String key) {
        if (key == null) {
            return "-";
        }
        if (key.startsWith("default:")) {
            String rest = key.substring("default:".length());
            boolean slim = rest.startsWith("slim/");
            String name = rest.substring(rest.indexOf('/') + 1);
            name = name.isEmpty() ? name : Character.toUpperCase(name.charAt(0)) + name.substring(1);
            return I18n.get(slim ? "minecrafttweak.streamer.skin.default_slim" : "minecrafttweak.streamer.skin.default", name);
        }
        if (key.startsWith("file:")) {
            String name = key.substring("file:".length());
            return name.toLowerCase(Locale.ROOT).endsWith(".png") ? name.substring(0, name.length() - 4) : name;
        }
        return key;
    }

    /** 置きかえ先のスキンを用意する（画像は使うときにはじめて読む）。読めなければ null。 */
    private static synchronized Choice choice(String key) {
        if (key == null || BROKEN.contains(key)) {
            return null;
        }
        Choice c = CHOICES.get(key);
        if (c != null) {
            return c;
        }
        if (key.startsWith("default:")) {
            String rest = key.substring("default:".length());
            boolean slim = rest.startsWith("slim/");
//#if MC>=11904
            c = new Choice(ResourceLocation.fromNamespaceAndPath("minecraft", "textures/entity/player/" + rest + ".png"), slim);
//#else
            c = new Choice(ResourceLocation.fromNamespaceAndPath("minecraft", slim ? "textures/entity/alex.png" : "textures/entity/steve.png"), slim);
//#endif
        } else if (key.startsWith("file:")) {
            c = loadFile(key.substring("file:".length()));
        }
        if (c == null) {
            BROKEN.add(key);
            return null;
        }
        CHOICES.put(key, c);
        return c;
    }

    private static Choice loadFile(String fileName) {
        if (fileName.contains("/") || fileName.contains("\\") || fileName.contains("..")) {
            return null;
        }
        Path file = skinsDir().resolve(fileName);
        if (!Files.isRegularFile(file)) {
            return null;
        }
        NativeImage image = null;
        try (InputStream in = Files.newInputStream(file)) {
            image = NativeImage.read(in);
            if (image.getWidth() != 64 || image.getHeight() != 64) {
                MinecraftTweak.LOGGER.warn("minEcraft twEEk: skin {} is not 64x64, skipped", fileName);
                image.close();
                return null;
            }
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath(MinecraftTweak.MODID, "streamer_skin/" + (textureCounter++));
            Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(image));
            return new Choice(id, fileName.toLowerCase(Locale.ROOT).contains("slim"));
        } catch (Exception e) {
            MinecraftTweak.LOGGER.warn("minEcraft twEEk: could not load skin {}", fileName, e);
            if (image != null) {
                image.close();
            }
            return null;
        }
    }

    /** 機能をオフにしたとき: 読んだ画像と置きかえの表を捨てる（メモリの方針）。 */
    public static synchronized void release() {
        if (dirty) {
            save();
        }
        Minecraft mc = Minecraft.getInstance();
        for (Choice c : CHOICES.values()) {
            if (MinecraftTweak.MODID.equals(c.texture().getNamespace())) {
                mc.execute(() -> mc.getTextureManager().release(c.texture()));
            }
        }
        CHOICES.clear();
        BROKEN.clear();
        pool = null;
        words = new Word[0];
        clearCaches();
    }

    /** 画像を差しかえたとき用: 読んだ画像を捨てて、次に使うときに読み直す。 */
    public static synchronized void reloadImages() {
        Minecraft mc = Minecraft.getInstance();
        for (Choice c : CHOICES.values()) {
            if (MinecraftTweak.MODID.equals(c.texture().getNamespace())) {
                mc.getTextureManager().release(c.texture());
            }
        }
        CHOICES.clear();
        rescan();
    }

    // ---------------------------------------------------------------- 保存

    private static Path configDir() {
        return Minecraft.getInstance().gameDirectory.toPath().resolve("config").resolve(MinecraftTweak.MODID);
    }

    private static Path dataFile() {
        return configDir().resolve("streamer_players.json");
    }

    private static void load() {
        if (loaded) {
            return;
        }
        loaded = true;
        Path file = dataFile();
        if (!Files.isRegularFile(file)) {
            return;
        }
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            JsonObject root = GSON.fromJson(reader, JsonObject.class);
            if (root == null) {
                return;
            }
            if (root.has("next")) {
                next = Math.max(1, root.get("next").getAsInt());
            }
            if (root.has("players")) {
                JsonObject players = root.getAsJsonObject("players");
                for (String key : players.keySet()) {
                    try {
                        Entry e = GSON.fromJson(players.get(key), Entry.class);
                        if (e != null) {
                            ENTRIES.put(UUID.fromString(key), e);
                        }
                    } catch (RuntimeException ignored) {
                        // 壊れた行は飛ばす
                    }
                }
            }
        } catch (Exception e) {
            MinecraftTweak.LOGGER.warn("minEcraft twEEk: could not read {}", file, e);
        }
    }

    public static synchronized void save() {
        dirty = false;
        JsonObject root = new JsonObject();
        root.addProperty("next", next);
        JsonObject players = new JsonObject();
        for (Map.Entry<UUID, Entry> e : ENTRIES.entrySet()) {
            players.add(e.getKey().toString(), GSON.toJsonTree(e.getValue()));
        }
        root.add("players", players);
        Path file = dataFile();
        try {
            Files.createDirectories(file.getParent());
            try (Writer writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
                GSON.toJson(root, writer);
            }
        } catch (Exception e) {
            MinecraftTweak.LOGGER.warn("minEcraft twEEk: could not save {}", file, e);
        }
    }
}
