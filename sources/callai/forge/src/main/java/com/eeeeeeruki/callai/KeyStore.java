package com.eeeeeeruki.callai;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;

import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * プレイヤーごとのAPIキー（serverconfig/callai-keys.json）。
 * キーの種類は gemini / claude / openai / search（Tavily）。
 * 使う順番は、種類ごとに「借りているキー → 自分のキー → サーバーのキー」です。
 */
public final class KeyStore {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static Map<String, Entry> entries;
    private static Path loadedFrom;

    public static final class Entry {
        public String name = "";
        /** Gemini のキー（昔からの場所） */
        public String key = "";
        /** Gemini 以外のキー（claude / openai / search） */
        public Map<String, String> keys = new LinkedHashMap<>();
        /** 人に貸すか。お金がかかることがあるので、自分で /ai key share true にするまでは貸さない */
        public boolean isPublic = false;
        public String use = "";
    }

    /** キーの種類 */
    public static final List<String> KINDS = List.of("gemini", "claude", "openai", "search");

    public static String kindName(String kind) {
        return switch (kind) {
            case "claude" -> "Claude";
            case "openai" -> "OpenAI互換";
            case "search" -> "検索（Tavily）";
            case "sub" -> "サブのモデル";
            default -> "Gemini";
        };
    }

    /** 今のつなぐ先のキーの種類 */
    public static String currentKind() {
        return GeminiChat.useClaude() ? "claude" : GeminiChat.useOpenAI() ? "openai" : "gemini";
    }

    private static String own(Entry e, String kind) {
        if (e == null) return "";
        String v = kind.equals("gemini") ? e.key : e.keys.getOrDefault(kind, "");
        return v == null ? "" : v.trim();
    }

    /** 自分のキー（無ければ空文字） */
    public static synchronized String ownKey(ServerPlayer player, String kind) {
        return own(entry(player), kind);
    }

    private static boolean hasAny(Entry e) {
        for (String k : KINDS) if (!own(e, k).isEmpty()) return true;
        return false;
    }

    private static ModConfigValue serverValue(String kind) {
        return switch (kind) {
            case "claude" -> new ModConfigValue(GeminiConfig.CLAUDE_API_KEY::get, GeminiConfig.CLAUDE_API_KEY::set, GeminiConfig.CLAUDE_API_KEY::save);
            case "openai" -> new ModConfigValue(GeminiConfig.OPENAI_API_KEY::get, GeminiConfig.OPENAI_API_KEY::set, GeminiConfig.OPENAI_API_KEY::save);
            case "search" -> new ModConfigValue(GeminiConfig.TAVILY_API_KEY::get, GeminiConfig.TAVILY_API_KEY::set, GeminiConfig.TAVILY_API_KEY::save);
            case "sub" -> new ModConfigValue(GeminiConfig.SUB_API_KEY::get, GeminiConfig.SUB_API_KEY::set, GeminiConfig.SUB_API_KEY::save);
            default -> new ModConfigValue(GeminiConfig.API_KEY::get, GeminiConfig.API_KEY::set, GeminiConfig.API_KEY::save);
        };
    }

    private record ModConfigValue(java.util.function.Supplier<String> get, java.util.function.Consumer<String> set, Runnable save) {}

    /** サーバーのキー（設定ファイル。無ければ空文字） */
    public static String serverKey(String kind) {
        String v = serverValue(kind).get().get();
        return v == null ? "" : Secrets.dec(v).trim();
    }

    public static void setServerKey(String kind, String key) {
        ModConfigValue v = serverValue(kind);
        v.set().accept(key == null || key.isBlank() ? "" : Secrets.enc(key.trim()));
        v.save().run();
    }

    public record Resolved(String key, String source) {}

    private KeyStore() {}

    public static String defaultKey() {
        return serverKey("gemini");
    }

    public static void setDefaultKey(String key) {
        setServerKey("gemini", key);
    }

    public static synchronized Resolved resolve(ServerPlayer player) {
        return resolve(player, "gemini");
    }

    /** このプレイヤーが使うキー（借りているキー → 自分のキー → サーバーのキー） */
    public static synchronized Resolved resolve(ServerPlayer player, String kind) {
        Map<String, Entry> map = load(player.getServer());
        Entry me = map.get(id(player));
        if (me != null && !me.use.isEmpty()) {
            Entry lender = map.get(me.use);
            if (lender != null && lender.isPublic && !own(lender, kind).isEmpty()) {
                return new Resolved(own(lender, kind), lender.name + "さんのキー");
            }
        }
        if (!own(me, kind).isEmpty()) return new Resolved(own(me, kind), "あなたのキー");
        String s = serverKey(kind);
        return new Resolved(s, s.isEmpty() ? "なし" : "サーバーのキー");
    }

    public static String keyFor(ServerPlayer player) {
        return resolve(player).key();
    }

    public static String keyFor(ServerPlayer player, String kind) {
        return resolve(player, kind).key();
    }

    public static synchronized Entry entry(ServerPlayer player) {
        return load(player.getServer()).get(id(player));
    }

    public static synchronized void setOwnKey(ServerPlayer player, String key, boolean isPublic) {
        setOwnKey(player, "gemini", key, isPublic);
    }

    /** 自分のキーを設定します。isPublic が null なら、貸す・貸さないは今のまま */
    public static synchronized void setOwnKey(ServerPlayer player, String kind, String key, Boolean isPublic) {
        Entry e = touch(player);
        String v = key == null ? "" : key.trim();
        if (kind.equals("gemini")) e.key = v;
        else if (v.isEmpty()) e.keys.remove(kind);
        else e.keys.put(kind, v);
        if (isPublic != null) e.isPublic = isPublic;
        save();
    }

    public static synchronized void clearOwnKey(ServerPlayer player) {
        clearOwnKey(player, "gemini");
    }

    public static synchronized void clearOwnKey(ServerPlayer player, String kind) {
        setOwnKey(player, kind, "", null);
    }

    public static synchronized void clearAllOwnKeys(ServerPlayer player) {
        Entry e = touch(player);
        e.key = "";
        e.keys.clear();
        save();
    }

    /** 自分のキーを人に貸すかどうか */
    public static synchronized void setPublic(ServerPlayer player, boolean isPublic) {
        Entry e = touch(player);
        e.isPublic = isPublic;
        save();
    }

    /** 貸しているキーの種類（例: Gemini・Claude） */
    private static String kindsOf(Entry e) {
        List<String> list = new ArrayList<>();
        for (String k : KINDS) if (!own(e, k).isEmpty()) list.add(kindName(k));
        return String.join("・", list);
    }

    /** name のキーを借ります。借りられたらその人の名前、ダメなら null を返します */
    public static synchronized String use(ServerPlayer player, String name) {
        Map<String, Entry> map = load(player.getServer());
        String lower = name.toLowerCase(Locale.ROOT);
        for (Map.Entry<String, Entry> me : map.entrySet()) {
            Entry e = me.getValue();
            if (e.name.toLowerCase(Locale.ROOT).equals(lower) && e.isPublic && hasAny(e)) {
                Entry own = touch(player);
                own.use = me.getKey();
                save();
                return e.name;
            }
        }
        return null;
    }

    public static synchronized void stopUsing(ServerPlayer player) {
        Entry e = entry(player);
        if (e == null || e.use.isEmpty()) return;
        e.use = "";
        save();
    }

    /** キーを貸している（public の）人の名前一覧 */
    public static synchronized List<String> lenders(MinecraftServer server) {
        List<String> list = new ArrayList<>();
        for (Entry e : load(server).values()) {
            if (e.isPublic && hasAny(e) && !e.name.isEmpty()) list.add(e.name);
        }
        list.sort(String.CASE_INSENSITIVE_ORDER);
        return list;
    }

    /** キーを貸している人と、そのキーの種類（例: Steve（Gemini・Claude）） */
    public static synchronized List<String> lenderInfo(MinecraftServer server) {
        List<String> list = new ArrayList<>();
        for (Entry e : load(server).values()) {
            if (e.isPublic && hasAny(e) && !e.name.isEmpty()) list.add(e.name + "（" + kindsOf(e) + "）");
        }
        list.sort(String.CASE_INSENSITIVE_ORDER);
        return list;
    }

    /** 借りている人の名前（借りていなければ空文字） */
    public static synchronized String borrowing(ServerPlayer player) {
        Entry me = entry(player);
        if (me == null || me.use.isEmpty()) return "";
        Entry lender = load(player.getServer()).get(me.use);
        return lender == null ? "" : lender.name;
    }

    public static synchronized void updateName(ServerPlayer player) {
        Entry e = load(player.getServer()).get(id(player));
        String name = player.getGameProfile().getName();
        if (e != null && !name.equals(e.name)) {
            e.name = name;
            save();
        }
    }

    /** サーバーが起動した時に読んで、暗号化されていないキーがあれば暗号化して保存し直します */
    public static synchronized void migrate(MinecraftServer server) {
        load(server);
    }

    public static synchronized void unload() {
        entries = null;
        loadedFrom = null;
    }

    private static String id(ServerPlayer player) {
        return player.getUUID().toString();
    }

    private static Entry touch(ServerPlayer player) {
        Map<String, Entry> map = load(player.getServer());
        Entry e = map.computeIfAbsent(id(player), k -> new Entry());
        e.name = player.getGameProfile().getName();
        return e;
    }

    private static Map<String, Entry> load(MinecraftServer server) {
        Path dir = server.getWorldPath(LevelResource.ROOT).resolve("serverconfig");
        Path file = dir.resolve("callai-keys.json");
        if (entries != null && file.equals(loadedFrom)) return entries;

        entries = new LinkedHashMap<>();
        loadedFrom = file;
        try {
            if (Files.exists(file)) {
                try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                    Map<String, Entry> m = GSON.fromJson(r, new TypeToken<Map<String, Entry>>() {}.getType());
                    if (m != null) entries.putAll(m);
                }
            } else {
                // v1.5.0 の自分だけのキーを引き継ぐ
                Path old = dir.resolve("callai-private-keys.json");
                if (Files.exists(old)) {
                    try (Reader r = Files.newBufferedReader(old, StandardCharsets.UTF_8)) {
                        Map<String, String> m = GSON.fromJson(r, new TypeToken<Map<String, String>>() {}.getType());
                        if (m != null) {
                            for (Map.Entry<String, String> me : m.entrySet()) {
                                Entry e = new Entry();
                                e.key = me.getValue() == null ? "" : me.getValue();
                                e.isPublic = false;
                                entries.put(me.getKey(), e);
                            }
                        }
                    }
                    save();
                }
            }
        } catch (Exception e) {
            CallAI.LOGGER.warn("Failed to read API keys: {}", e.toString());
            SafeFile.broken(file);
        }
        entries.values().removeIf(java.util.Objects::isNull);
        boolean plain = false;
        for (Entry e : entries.values()) {
            if (e.name == null) e.name = "";
            if (e.key == null) e.key = "";
            if (e.use == null) e.use = "";
            if (e.keys == null) e.keys = new LinkedHashMap<>();
            // ファイルには暗号化して保存し、メモリの中では元に戻して使う
            if (!e.key.isBlank() && !Secrets.isEncrypted(e.key)) plain = true;
            e.key = Secrets.dec(e.key);
            for (Map.Entry<String, String> ke : e.keys.entrySet()) {
                String v = ke.getValue() == null ? "" : ke.getValue();
                if (!v.isBlank() && !Secrets.isEncrypted(v)) plain = true;
                ke.setValue(Secrets.dec(v));
            }
        }
        if (plain) save();
        return entries;
    }

    private static void save() {
        if (entries == null || loadedFrom == null) return;
        try {
            Files.createDirectories(loadedFrom.getParent());
            {
                Map<String, Entry> out = new LinkedHashMap<>();
                for (Map.Entry<String, Entry> me : entries.entrySet()) {
                    Entry src = me.getValue();
                    Entry e = new Entry();
                    e.name = src.name;
                    e.key = Secrets.enc(src.key);
                    for (Map.Entry<String, String> ke : src.keys.entrySet()) {
                        if (ke.getValue() != null && !ke.getValue().isBlank()) e.keys.put(ke.getKey(), Secrets.enc(ke.getValue()));
                    }
                    e.isPublic = src.isPublic;
                    e.use = src.use;
                    out.put(me.getKey(), e);
                }
                SafeFile.write(loadedFrom, GSON.toJson(out));
            }
        } catch (Exception e) {
            CallAI.LOGGER.warn("Failed to save API keys: {}", e.toString());
        }
    }
}
