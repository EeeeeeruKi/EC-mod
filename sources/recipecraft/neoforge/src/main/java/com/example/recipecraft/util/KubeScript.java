package com.example.recipecraft.util;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 編集内容を KubeJS のサーバースクリプト（kubejs/server_scripts に置く .js）にする。
 * <ul>
 *     <li>変えた・作ったレシピ: {@code event.custom({...}).id('...')}。元と同じIDで足すと、KubeJS は元のレシピを置き換える</li>
 *     <li>削除したレシピ: {@code event.remove({ id: '...' })}</li>
 *     <li>ほかのスクリプトが足したレシピ: event.remove では消せず、同じIDで足すとどちらが残るか決まらない。
 *     そのため動く行にはせず、元のスクリプトを直してもらうためのコメントにする</li>
 * </ul>
 * 入力は {@link BackupCodec#toJson} の形に、サーバーが "scripted"（データパックに無いレシピのIDと元の中身）と
 * "changed"（ほかのスクリプトなどで変わっていたレシピのID）を足したもの。
 */
public final class KubeScript {
    public static final String SCRIPTED = "scripted";
    public static final String CHANGED = "changed";
    /** 1つの関数に書くレシピの数。とても多いときに、1つの関数が大きくなりすぎないように分ける。 */
    private static final int PER_BLOCK = 200;
    private static final Gson PRETTY = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final Gson COMPACT = new GsonBuilder().disableHtmlEscaping().create();

    /** コメントの文章（翻訳）。 */
    public interface Texts {
        String get(String key, Object... args);
    }

    /** text: スクリプト、count: 動く行にしたレシピの数、manual: 手で直してもらうレシピの数。 */
    public record Result(String text, int count, int manual) {
    }

    private KubeScript() {
    }

    public static Result write(JsonObject root, String world, String time, Texts texts) {
        JsonObject overrides = object(root, "overrides");
        JsonObject scripted = object(root, SCRIPTED);
        Set<String> changed = new HashSet<>(strings(root, CHANGED));

        List<String> removes = new ArrayList<>();
        List<String> customs = new ArrayList<>();
        List<String> manual = new ArrayList<>();
        for (String id : strings(root, "removed")) {
            if (scripted.has(id)) {
                manual.add(comment(texts.get("recipecraft.kubejs.manual_removed", id)) + original(scripted, id, texts));
            } else {
                removes.add("  event.remove({ id: '" + id + "' })\n");
            }
        }
        for (Map.Entry<String, JsonElement> e : overrides.entrySet()) {
            String id = e.getKey();
            if (scripted.has(id)) {
                manual.add(comment(texts.get("recipecraft.kubejs.manual_edited", id)) + original(scripted, id, texts)
                        + comment(texts.get("recipecraft.kubejs.manual_new"))
                        + comment("event.custom(" + safe(COMPACT.toJson(e.getValue())) + ")"));
                continue;
            }
            String note = changed.contains(id) ? "  " + comment(texts.get("recipecraft.kubejs.changed")) : "";
            customs.add(note + "  event.custom(" + safe(PRETTY.toJson(e.getValue())).replace("\n", "\n  ")
                    + ").id('" + id + "')\n");
        }

        StringBuilder out = new StringBuilder();
        out.append(comment(texts.get("recipecraft.kubejs.header")));
        out.append(comment(texts.get("recipecraft.kubejs.info", world, time, removes.size() + customs.size())));
        out.append(comment(texts.get("recipecraft.kubejs.howto")));
        out.append(comment(texts.get("recipecraft.kubejs.priority")));
        block(out, removes, texts.get("recipecraft.kubejs.removed"));
        block(out, customs, texts.get("recipecraft.kubejs.edited"));
        if (!manual.isEmpty()) {
            out.append('\n').append(comment("==== " + texts.get("recipecraft.kubejs.manual") + " ===="));
            manual.forEach(m -> out.append("//\n").append(m));
        }
        return new Result(out.toString(), removes.size() + customs.size(), manual.size());
    }

    private static void block(StringBuilder out, List<String> lines, String title) {
        for (int i = 0; i < lines.size(); i += PER_BLOCK) {
            out.append('\n').append(comment(title)).append("ServerEvents.recipes(event => {\n");
            lines.subList(i, Math.min(lines.size(), i + PER_BLOCK)).forEach(out::append);
            out.append("})\n");
        }
    }

    private static String original(JsonObject scripted, String id, Texts texts) {
        JsonElement json = scripted.get(id);
        return json.isJsonObject() && json.getAsJsonObject().size() > 0
                ? comment(texts.get("recipecraft.kubejs.manual_original", safe(COMPACT.toJson(json)))) : "";
    }

    /** 1行のコメント。ワールド名などに改行が入っていても、コメントの外に出ないようにする。 */
    private static String comment(String text) {
        return "// " + safe(text).replaceAll("[\\r\\n\\u0085]+", " ") + "\n";
    }

    /** JSON ではそのまま書けて、JavaScript では改行として扱われる文字を置き換える。 */
    private static String safe(String s) {
        return s.replace(String.valueOf((char) 0x2028), "\\u2028").replace(String.valueOf((char) 0x2029), "\\u2029");
    }

    private static JsonObject object(JsonObject root, String key) {
        return root.has(key) && root.get(key).isJsonObject() ? root.getAsJsonObject(key) : new JsonObject();
    }

    private static List<String> strings(JsonObject root, String key) {
        List<String> list = new ArrayList<>();
        if (root.has(key) && root.get(key).isJsonArray()) {
            JsonArray arr = root.getAsJsonArray(key);
            arr.forEach(el -> list.add(el.getAsString()));
        }
        return list;
    }
}
