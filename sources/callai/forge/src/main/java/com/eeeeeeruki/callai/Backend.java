package com.eeeeeeruki.callai;

import com.google.gson.JsonObject;
import net.minecraft.server.level.ServerPlayer;

import java.util.Locale;
import java.util.concurrent.CompletableFuture;

/** AIの送り先（メインのモデルか、サブのモデル） */
public record Backend(boolean openai, String url, String key, String model, boolean sub) {

    public CompletableFuture<JsonObject> call(JsonObject body, int timeoutSeconds) {
        if (openai) return OpenAIClient.call(url, key, model, body, timeoutSeconds);
        JsonObject b = body;
        if (b.has("_lite")) {
            b = b.deepCopy();
            b.remove("_lite");
        }
        return GeminiClient.call(key, model, b, timeoutSeconds);
    }

    /** キーが無いなど、送っても失敗するとわかっているなら false */
    public boolean usable() {
        if (model == null || model.isBlank()) return false;
        return openai ? url != null && !url.isBlank() : key != null && !key.isBlank();
    }

    /** メインのモデル（player が null ならデフォルトのキー） */
    public static Backend main(ServerPlayer player) {
        boolean openai = GeminiChat.useOpenAI();
        String key = openai ? Secrets.dec(GeminiConfig.OPENAI_API_KEY.get()).trim()
                : player != null ? KeyStore.keyFor(player) : KeyStore.defaultKey();
        return new Backend(openai, GeminiConfig.OPENAI_BASE_URL.get().trim(), key,
                openai ? GeminiConfig.OPENAI_MODEL.get().trim() : GeminiConfig.MODEL.get().trim(), false);
    }

    /** サブのモデル。設定されていなければ null */
    public static Backend sub(ServerPlayer player) {
        String p = GeminiConfig.SUB_PROVIDER.get().trim().toLowerCase(Locale.ROOT);
        if (!p.equals("gemini") && !p.equals("openai")) return null;
        boolean openai = p.equals("openai");
        String model = GeminiConfig.SUB_MODEL.get().trim();
        String subKey = Secrets.dec(GeminiConfig.SUB_API_KEY.get()).trim();
        String url = GeminiConfig.SUB_URL.get().trim();
        if (url.isEmpty()) url = GeminiConfig.OPENAI_BASE_URL.get().trim();
        String key;
        if (!subKey.isEmpty()) key = subKey;
        else if (openai) key = Secrets.dec(GeminiConfig.OPENAI_API_KEY.get()).trim();
        else key = player != null ? KeyStore.keyFor(player) : KeyStore.defaultKey();
        Backend b = new Backend(openai, url, key, model, true);
        return b.usable() ? b : null;
    }
}
