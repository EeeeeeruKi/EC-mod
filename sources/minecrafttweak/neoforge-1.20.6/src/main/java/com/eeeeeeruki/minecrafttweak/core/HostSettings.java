package com.eeeeeeruki.minecrafttweak.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * サーバー（ホスト）の設定に合わせる仕組み。
 *
 * - サーバーで動く機能（{@link Feature#hostControlled()} が true のもの）は、ほかの人のサーバーに入っている間、
 *   クライアントでもホストのオン/オフと詳細設定を使う（自分の設定ファイルは書きかえない）。
 * - クライアントは、入ってから1秒後と、そのあと1分ごとに、ホストの設定をたずねる。
 *   通信はチャットの画像の「画像をください」「画像のデータ」を使い、番号の代わりに {@link #REQUEST_ID} を入れる
 *   （新しい通信路を足さないので、古い版のサーバーやクライアントでも困らない）。
 * - 1人プレイと、LAN を開いている本人は、ホストが自分なので使わない。
 */
public final class HostSettings {
    /** 「ホストの設定をください」の印（チャットの画像の番号の代わりに入れる）。画像の番号には使わない形。 */
    public static final String REQUEST_ID = "@host";
    /** OP（レベル3以上）がクライアントからサーバーの設定を変えるときの印（チャットの画像の送り道を借りる）。 */
    public static final String EDIT_CAPTION = "@hostset";
    /** 機能の id の後ろに付けると、「サーバーが許可するか・上限」の側になる（{@link Feature#bannable()}。on が false なら禁止）。 */
    public static final String LIMIT = "@limit";
    /** たずねる間（tick）。 */
    private static final int INTERVAL = 20 * 60;

    /** 機能の id → オン/オフ。null ならホストの設定を使っていない。 */
    private static volatile Map<String, Boolean> enabled;
    /** 「機能の id.設定の id」→ 値（t / f / 数字 / 文字）。 */
    private static volatile Map<String, String> options = Collections.emptyMap();
    private static int ticks;
    /** ほかの人のサーバーに入っているか（そのサーバーにこのMODがあるかは問わない）。 */
    private static volatile boolean remote;

    private HostSettings() {
    }

    /** いまホストの設定に合わせているか。 */
    public static boolean active() {
        return enabled != null;
    }

    /** ホストでのオン/オフ。分からなければ null。 */
    public static Boolean enabled(String featureId) {
        Map<String, Boolean> map = enabled;
        return map == null ? null : map.get(featureId);
    }

    /** クライアント: ほかの人のサーバーに入っているかを、毎 tick 知らせる。 */
    public static void setRemote(boolean value) {
        remote = value;
    }

    /** ほかの人のサーバーに入っているか（1人プレイと、LAN を開いている本人は false）。 */
    public static boolean onRemoteServer() {
        return remote;
    }

    /** ホストでの詳細設定の値（文字のまま）。分からなければ null。 */
    public static String text(String featureId, String optionId) {
        return enabled == null ? null : options.get(featureId + "." + optionId);
    }

    /** ホストでの詳細設定の数字。ホストに合わせていないか、分からなければ local をそのまま返す。 */
    public static double number(String featureId, String optionId, double local) {
        if (enabled == null) {
            return local;
        }
        String v = options.get(featureId + "." + optionId);
        if (v == null) {
            return local;
        }
        try {
            return Double.parseDouble(v);
        } catch (NumberFormatException e) {
            return local;
        }
    }

    // ---------------------------------------------------------------- サーバー側

    /** サーバーの設定をまとめる（ホストに合わせる機能だけ）。 */
    public static byte[] build() {
        JsonObject root = new JsonObject();
        for (Feature f : Features.all()) {
            if (f.hasServerRule() && f.available()) {
                JsonObject limit = new JsonObject();
                limit.addProperty("on", !f.serverBanLocally());
                JsonObject caps = new JsonObject();
                for (FeatureOption opt : f.limits()) {
                    caps.addProperty(opt.id(), opt.textValue());
                }
                limit.add("o", caps);
                root.add(f.id() + LIMIT, limit);
            }
            if (!f.hostControlled() || !f.available()) {
                continue;
            }
            JsonObject o = new JsonObject();
            o.addProperty("on", f.isEnabledLocally());
            JsonObject opts = new JsonObject();
            for (FeatureOption opt : f.options()) {
                if (opt.local() || opt.secret()) {
                    continue; // 自分のPCだけの設定と、人に見せない設定は送らない
                }
                opts.addProperty(opt.id(), opt.type() == FeatureOption.Type.STRING ? opt.editText() : opt.textValue());
            }
            o.add("o", opts);
            root.add(f.id(), o);
        }
        ChatMerge.writeHost(root);
        return root.toString().getBytes(StandardCharsets.UTF_8);
    }

    // ---------------------------------------------------------------- クライアント側

    /** ホストの設定が届いた。 */
    public static void apply(byte[] data) {
        try {
            JsonObject root = new JsonParser().parse(new String(data, StandardCharsets.UTF_8)).getAsJsonObject();
            Map<String, Boolean> on = new HashMap<>();
            Map<String, String> opts = new HashMap<>();
            for (Map.Entry<String, JsonElement> e : root.entrySet()) {
                JsonObject o = e.getValue().getAsJsonObject();
                on.put(e.getKey(), o.get("on").getAsBoolean());
                if (o.has("o")) {
                    for (Map.Entry<String, JsonElement> v : o.getAsJsonObject("o").entrySet()) {
                        opts.put(e.getKey() + "." + v.getKey(), v.getValue().getAsString());
                    }
                }
            }
            ChatMerge.readHost(on, opts);
            options = opts;
            enabled = on;
        } catch (RuntimeException ignored) {
            // こわれたデータは使わない（自分の設定のまま）
        }
    }

    /** 変更を送ったあと、サーバーの返事を待たずに画面へ出す（返事が来たら正しい値に置きかわる）。 */
    public static void localSet(String featureId, boolean on) {
        Map<String, Boolean> map = enabled;
        if (map == null) {
            return;
        }
        Map<String, Boolean> copy = new HashMap<>(map);
        copy.put(featureId, on);
        enabled = copy;
    }

    /** 詳細設定を変えたあと、サーバーの返事を待たずに画面へ出す。 */
    public static void localSetOption(String featureId, String optionId, String value) {
        if (enabled == null) {
            return;
        }
        Map<String, String> copy = new HashMap<>(options);
        copy.put(featureId + "." + optionId, value);
        options = copy;
    }

    /** サーバーから抜けたとき。 */
    public static void clear() {
        enabled = null;
        options = Collections.emptyMap();
        ticks = 0;
    }

    /**
     * クライアントの毎 tick。たずねるときなら true（入ってから1秒後と、そのあと1分ごと）。
     * remote は「ほかの人のサーバーに入っていて、そのサーバーにこのmodがある」とき true。
     */
    public static boolean shouldRequest(boolean remote) {
        if (!remote) {
            if (enabled != null) {
                clear();
            }
            ticks = 0;
            return false;
        }
        ticks++;
        return ticks == 20 || (ticks > 20 && (ticks - 20) % INTERVAL == 0);
    }
}
