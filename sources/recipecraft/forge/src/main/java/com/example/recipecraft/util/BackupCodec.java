package com.example.recipecraft.util;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * バックアップの中身（改変・新規作成したレシピのJSONと、削除したレシピのID）と、その書き出し形式。
 * <ul>
 *     <li>ファイル: そのままのJSON（人が読んで直せる）</li>
 *     <li>コード: "RCB1:" + gzip で縮めたJSONを Base64 にしたもの（チャットなどで渡せる）</li>
 * </ul>
 * サーバーとクライアントの両方で使う。
 */
public final class BackupCodec {
    public static final String PREFIX = "RCB1:";
    public static final int FORMAT = 1;
    /** 展開後の大きさの上限（壊れた・悪意のあるコードでメモリを使い切らないように）。 */
    private static final int MAX_BYTES = 32 * 1024 * 1024;
    private static final Gson COMPACT = new GsonBuilder().disableHtmlEscaping().create();
    private static final Gson PRETTY = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private BackupCodec() {
    }

    public record Snapshot(String name, long created, Map<ResourceLocation, JsonObject> overrides,
                           Set<ResourceLocation> removed,
                           /* KubeJS の自動IDのレシピの指紋。古い版では無視される */ Map<ResourceLocation, String> origins) {
        /** 変更したレシピの数（削除も含む）。 */
        public int size() {
            return overrides.size() + removed.size();
        }

        public boolean isEmpty() {
            return overrides.isEmpty() && removed.isEmpty();
        }

        public Snapshot withName(String newName, long newCreated) {
            return new Snapshot(newName, newCreated, overrides, removed, origins);
        }
    }

    public static JsonObject toJson(Snapshot s) {
        JsonObject root = new JsonObject();
        root.addProperty("format", FORMAT);
        root.addProperty("name", s.name());
        root.addProperty("created", s.created());
        JsonObject overrides = new JsonObject();
        s.overrides().forEach((id, json) -> overrides.add(id.toString(), json));
        root.add("overrides", overrides);
        JsonArray removed = new JsonArray();
        s.removed().forEach(id -> removed.add(id.toString()));
        root.add("removed", removed);
        if (!s.origins().isEmpty()) {
            JsonObject origins = new JsonObject();
            s.origins().forEach((id, print) -> origins.addProperty(id.toString(), print));
            root.add("origins", origins);
        }
        return root;
    }

    /** 古い形式（removed の無いバックアップ）も読める。 */
    public static Snapshot fromJson(JsonObject root) {
        if (!root.has("overrides") && !root.has("removed")) {
            throw new IllegalArgumentException("Not a recipecraft backup");
        }
        String name = root.has("name") && root.get("name").isJsonPrimitive() ? root.get("name").getAsString() : "";
        long created = root.has("created") && root.get("created").isJsonPrimitive() ? root.get("created").getAsLong() : 0L;
        Map<ResourceLocation, JsonObject> overrides = new LinkedHashMap<>();
        if (root.has("overrides") && root.get("overrides").isJsonObject()) {
            for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("overrides").entrySet()) {
                ResourceLocation id = ResourceLocation.tryParse(e.getKey());
                if (id != null && e.getValue().isJsonObject()) {
                    overrides.put(id, e.getValue().getAsJsonObject());
                }
            }
        }
        Set<ResourceLocation> removed = new LinkedHashSet<>();
        if (root.has("removed") && root.get("removed").isJsonArray()) {
            for (JsonElement el : root.getAsJsonArray("removed")) {
                if (!el.isJsonPrimitive()) {
                    continue;
                }
                ResourceLocation id = ResourceLocation.tryParse(el.getAsString());
                if (id != null && !overrides.containsKey(id)) {
                    removed.add(id);
                }
            }
        }
        Map<ResourceLocation, String> origins = new LinkedHashMap<>();
        if (root.has("origins") && root.get("origins").isJsonObject()) {
            for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("origins").entrySet()) {
                ResourceLocation id = ResourceLocation.tryParse(e.getKey());
                if (id != null && e.getValue().isJsonPrimitive()) {
                    origins.put(id, e.getValue().getAsString());
                }
            }
        }
        return new Snapshot(name, created, overrides, removed, origins);
    }

    /** ファイル用（読みやすいJSON）。 */
    public static String pretty(Snapshot s) {
        return PRETTY.toJson(toJson(s));
    }

    /** コード用（縮めて Base64 にしたもの）。 */
    public static String encode(Snapshot s) {
        return encode(toJson(s));
    }

    public static String encode(JsonObject root) {
        byte[] raw = COMPACT.toJson(root).getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (GZIPOutputStream gzip = new GZIPOutputStream(bytes)) {
            gzip.write(raw);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return PREFIX + Base64.getEncoder().encodeToString(bytes.toByteArray());
    }

    /** コードでもJSON（ファイルの中身）でも読める。読めなければ RuntimeException。 */
    public static Snapshot decode(String text) {
        return fromJson(decodeJson(text));
    }

    public static JsonObject decodeJson(String text) {
        String t = text == null ? "" : text.trim();
        if (t.startsWith("﻿")) {
            t = t.substring(1).trim();
        }
        if (t.startsWith("{")) {
            return JsonParser.parseString(t).getAsJsonObject();
        }
        if (t.startsWith(PREFIX)) {
            t = t.substring(PREFIX.length());
        }
        t = t.replaceAll("\\s+", "");
        byte[] zipped = Base64.getDecoder().decode(t);
        try (InputStream in = new GZIPInputStream(new ByteArrayInputStream(zipped))) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                if (out.size() > MAX_BYTES) {
                    throw new IllegalArgumentException("Backup is too large");
                }
            }
            return JsonParser.parseString(out.toString(StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (IOException e) {
            throw new IllegalArgumentException(e.getMessage(), e);
        }
    }

    /** パケットの大きさの上限に収まるように分ける。 */
    public static List<String> split(String s, int size) {
        List<String> parts = new ArrayList<>();
        for (int i = 0; i < s.length(); i += size) {
            parts.add(s.substring(i, Math.min(s.length(), i + size)));
        }
        if (parts.isEmpty()) {
            parts.add("");
        }
        return parts;
    }
}
