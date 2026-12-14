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
            return new Backend("claude", ClaudeClient.DEFAULT_URL, Secrets.dec(GeminiConfig.CLAUDE_API_KEY.get()).trim(),
                    GeminiConfig.CLAUDE_MODEL.get().trim(), false);
        }
        if (p.equals("openai")) {
            return new Backend("openai", GeminiConfig.OPENAI_BASE_URL.get().trim(),
                    Secrets.dec(GeminiConfig.OPENAI_API_KEY.get()).trim(), GeminiConfig.OPENAI_MODEL.get().trim(), false);
        }
        String key = player != null ? KeyStore.keyFor(player) : KeyStore.defaultKey();
        return new Backend("gemini", "", key, GeminiConfig.MODEL.get().trim(), false);
    }

    /** サブのモデル。設定されていなければ null */
    public static Backend sub(ServerPlayer player) {
        String p = GeminiConfig.SUB_PROVIDER.get().trim().toLowerCase(Locale.ROOT);
        if (!p.equals("gemini") && !p.equals("openai") && !p.equals("claude")) return null;
        String model = GeminiConfig.SUB_MODEL.get().trim();
        String subKey = Secrets.dec(GeminiConfig.SUB_API_KEY.get()).trim();
        String url = GeminiConfig.SUB_URL.get().trim();
        String key;
        if (p.equals("openai")) {
            if (url.isEmpty()) url = GeminiConfig.OPENAI_BASE_URL.get().trim();
            key = !subKey.isEmpty() ? subKey : Secrets.dec(GeminiConfig.OPENAI_API_KEY.get()).trim();
        } else if (p.equals("claude")) {
            if (url.isEmpty()) url = ClaudeClient.DEFAULT_URL;
            key = !subKey.isEmpty() ? subKey : Secrets.dec(GeminiConfig.CLAUDE_API_KEY.get()).trim();
        } else {
            key = !subKey.isEmpty() ? subKey : player != null ? KeyStore.keyFor(player) : KeyStore.defaultKey();
        }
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
