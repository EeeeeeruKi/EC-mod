package com.eeeeeeruki.callai;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.server.level.ServerPlayer;

import java.util.Locale;
import java.util.concurrent.CompletableFuture;

/** AIの送り先（メインのモデルか、サブのモデル）。kind は gemini / openai / claude */
public record Backend(String kind, String url, String key, String model, boolean sub) {

    public boolean openai() {
        return kind.equals("openai");
    }

    public CompletableFuture<JsonObject> call(JsonObject body, int timeoutSeconds) {
        if (kind.equals("openai")) return OpenAIClient.call(url, key, model, body, timeoutSeconds);
        JsonObject b = body;
        // アドバイザーはメインのモデル（Claude）の時だけ
        boolean advisor = b.has("_advisor") && !sub;
        JsonObject compact = null;
        if (b.has("_lite") || b.has("_advisor") || b.has("_compact")) {
            b = b.deepCopy();
            if (b.has("_compact") && b.get("_compact").isJsonObject()) compact = b.getAsJsonObject("_compact");
            b.remove("_lite");
            b.remove("_advisor");
            b.remove("_compact");
        }
        if (kind.equals("claude")) return ClaudeClient.call(url, key, model, b, timeoutSeconds, advisor, compact);
        return GeminiClient.call(key, model, b, timeoutSeconds);
    }

    /** キーが無いなど、送っても失敗するとわかっているなら false */
    public boolean usable() {
        if (model == null || model.isBlank()) return false;
        return kind.equals("openai") ? url != null && !url.isBlank() : key != null && !key.isBlank();
    }

    /** メインのモデル（player が null ならデフォルトのキー） */
    public static Backend main(ServerPlayer player) {
        String p = GeminiConfig.PROVIDER.get().trim().toLowerCase(Locale.ROOT);
        if (p.equals("claude")) {
            return new Backend("claude", ClaudeClient.DEFAULT_URL, keyOf(player, "claude"),
                    GeminiConfig.CLAUDE_MODEL.get().trim(), false);
        }
        if (p.equals("openai")) {
            return new Backend("openai", GeminiConfig.OPENAI_BASE_URL.get().trim(),
                    keyOf(player, "openai"), GeminiConfig.OPENAI_MODEL.get().trim(), false);
        }
        return new Backend("gemini", "", keyOf(player, "gemini"), GeminiConfig.MODEL.get().trim(), false);
    }

    /** プレイヤーが使うキー（借りているキー → 自分のキー → サーバーのキー）。player が null ならサーバーのキー */
    static String keyOf(ServerPlayer player, String kind) {
        return player != null ? KeyStore.keyFor(player, kind) : KeyStore.serverKey(kind);
    }

    /** 同じサーバー（http/https・ホスト・ポート）を指しているか */
    static boolean sameServer(String a, String b) {
        try {
            java.net.URI x = java.net.URI.create(a.trim());
            java.net.URI y = java.net.URI.create(b.trim());
            return x.getHost() != null && x.getHost().equalsIgnoreCase(y.getHost())
                    && x.getScheme().equalsIgnoreCase(y.getScheme()) && x.getPort() == y.getPort();
        } catch (Exception e) {
            return false;
        }
    }

    /** サブのモデル。設定されていなければ null */
    public static Backend sub(ServerPlayer player) {
        String p = GeminiConfig.SUB_PROVIDER.get().trim().toLowerCase(Locale.ROOT);
        if (!p.equals("gemini") && !p.equals("openai") && !p.equals("claude")) return null;
        String model = GeminiConfig.SUB_MODEL.get().trim();
        String subKey = Secrets.dec(GeminiConfig.SUB_API_KEY.get()).trim();
        String url = GeminiConfig.SUB_URL.get().trim();
        // メインと違うサーバーにつなぐ時は、メインや人のキーを送らない（サブのキーだけ使う）
        boolean other = !url.isEmpty() && !p.equals("gemini")
                && !sameServer(url, p.equals("claude") ? ClaudeClient.DEFAULT_URL : GeminiConfig.OPENAI_BASE_URL.get().trim());
        String key;
        if (p.equals("openai")) {
            if (url.isEmpty()) url = GeminiConfig.OPENAI_BASE_URL.get().trim();
        } else if (p.equals("claude")) {
            if (url.isEmpty()) url = ClaudeClient.DEFAULT_URL;
        }
        // サブのキーが無ければ、メインと同じ順番（借りているキー → 自分のキー → サーバーのキー）で探す
        key = !subKey.isEmpty() ? subKey : other ? "" : keyOf(player, p);
        Backend b = new Backend(p, url, key, model, true);
        return b.usable() ? b : null;
    }

    /** システムプロンプトに、毎回変わる部分（ゲームの様子など）を別のパートとして足します（キャッシュを効かせるため） */
    public static void addDynamicSystem(JsonObject body, String dynamic) {
        if (dynamic == null || dynamic.isBlank() || !body.has("systemInstruction")) return;
        JsonArray parts = body.getAsJsonObject("systemInstruction").getAsJsonArray("parts");
        JsonObject p = new JsonObject();
        p.addProperty("text", dynamic);
        parts.add(p);
    }
}
