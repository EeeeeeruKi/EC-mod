package com.eeeeeeruki.callai;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/**
 * Claude の Messages API（/v1/messages）を呼びます。プロンプトキャッシングを使います。
 * 中では Gemini 形式の body を Claude 形式に直して送り、返事を Gemini 形式の candidate に直して返します。
 * キャッシュの区切り: システムプロンプトの変わらない部分（1つ目のパート）と、会話の最後。
 */
public final class ClaudeClient {
    public static final String DEFAULT_URL = "https://api.anthropic.com";
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    private ClaudeClient() {}

    public static CompletableFuture<JsonObject> call(String baseUrl, String apiKey, String model, JsonObject body,
                                                     int timeoutSeconds) {
        if (apiKey == null || apiKey.isBlank()) {
            return CompletableFuture.failedFuture(new GeminiClient.GeminiException(
                    "Claude のAPIキーが設定されていません（/ai claude key <キー>）"));
        }
        JsonObject req = convert(model, body);
        String url = baseUrl == null || baseUrl.isBlank() ? DEFAULT_URL : baseUrl.trim();
        while (url.endsWith("/")) url = url.substring(0, url.length() - 1);
        if (url.endsWith("/v1")) url = url.substring(0, url.length() - 3);
        if (!url.endsWith("/v1/messages")) url = url + "/v1/messages";
        HttpRequest r = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(timeoutSeconds))
                .header("content-type", "application/json; charset=utf-8")
                .header("x-api-key", apiKey.trim())
                .header("anthropic-version", "2023-06-01")
                .POST(HttpRequest.BodyPublishers.ofString(req.toString(), StandardCharsets.UTF_8))
                .build();
        return HTTP.sendAsync(r, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
                .thenApply(ClaudeClient::parse);
    }

    // ------------------------------------------------------------------
    // Gemini 形式 → Claude 形式
    // ------------------------------------------------------------------

    static JsonObject convert(String model, JsonObject body) {
        JsonObject req = new JsonObject();
        req.addProperty("model", model);
        req.addProperty("max_tokens", 8192);

        // システムプロンプト：1つ目（変わらない部分）にキャッシュの区切りを付ける
        if (body.has("systemInstruction")) {
            JsonArray sys = new JsonArray();
            boolean first = true;
            for (JsonElement pe : body.getAsJsonObject("systemInstruction").getAsJsonArray("parts")) {
                if (!pe.isJsonObject() || !pe.getAsJsonObject().has("text")) continue;
                String t = pe.getAsJsonObject().get("text").getAsString();
                if (t.isBlank()) continue;
                JsonObject b = text(t);
                if (first) b.add("cache_control", ephemeral());
                first = false;
                sys.add(b);
            }
            if (!sys.isEmpty()) req.add("system", sys);
        }

        JsonArray messages = new JsonArray();
        for (JsonElement ce : body.getAsJsonArray("contents")) {
            JsonObject c = ce.getAsJsonObject();
            boolean model_ = "model".equals(c.has("role") ? c.get("role").getAsString() : "user");
            JsonArray parts = c.has("parts") ? c.getAsJsonArray("parts") : new JsonArray();
            JsonArray blocks = new JsonArray();
            JsonArray raw = null;
            for (JsonElement pe : parts) {
                if (!pe.isJsonObject()) continue;
                JsonObject p = pe.getAsJsonObject();
                if (p.has("_claude") && p.get("_claude").isJsonArray()) {
                    raw = p.getAsJsonArray("_claude");
                } else if (p.has("thought") && p.get("thought").getAsBoolean()) {
                    // 考えている途中は送らない
                } else if (p.has("text")) {
                    String t = p.get("text").getAsString();
                    if (!t.isBlank()) blocks.add(text(t));
                } else if (p.has("inlineData")) {
                    JsonObject in = p.getAsJsonObject("inlineData");
                    JsonObject src = new JsonObject();
                    src.addProperty("type", "base64");
                    src.addProperty("media_type", in.get("mimeType").getAsString());
                    src.addProperty("data", in.get("data").getAsString());
                    JsonObject img = new JsonObject();
                    img.addProperty("type", "image");
                    img.add("source", src);
                    blocks.add(img);
                } else if (p.has("functionCall")) {
                    JsonObject fc = p.getAsJsonObject("functionCall");
                    JsonObject b = new JsonObject();
                    b.addProperty("type", "tool_use");
                    b.addProperty("id", fc.has("id") ? fc.get("id").getAsString() : "toolu_" + System.nanoTime());
                    b.addProperty("name", fc.get("name").getAsString());
                    b.add("input", fc.has("args") && fc.get("args").isJsonObject() ? fc.get("args") : new JsonObject());
                    blocks.add(b);
                } else if (p.has("functionResponse")) {
                    JsonObject fr = p.getAsJsonObject("functionResponse");
                    JsonObject b = new JsonObject();
                    b.addProperty("type", "tool_result");
                    b.addProperty("tool_use_id", fr.has("id") ? fr.get("id").getAsString() : "");
                    b.addProperty("content", fr.has("response") ? fr.get("response").toString() : "{}");
                    blocks.add(b);
                }
            }
            // Claude が返したそのままの形（考えた内容の署名など）があれば、それを使う
            if (model_ && raw != null) blocks = raw.deepCopy();
            if (blocks.isEmpty()) blocks.add(text("（なし）"));
            JsonObject m = new JsonObject();
            m.addProperty("role", model_ ? "assistant" : "user");
            m.add("content", blocks);
            messages.add(m);
        }
        // 会話の最後にもキャッシュの区切りを付ける（次の話しかけで、ここまでを使い回せる）
        if (!messages.isEmpty()) {
            JsonArray last = messages.get(messages.size() - 1).getAsJsonObject().getAsJsonArray("content");
            JsonObject lastBlock = last.get(last.size() - 1).getAsJsonObject();
            String type = lastBlock.has("type") ? lastBlock.get("type").getAsString() : "";
            if (!type.equals("thinking") && !type.equals("redacted_thinking")) lastBlock.add("cache_control", ephemeral());
        }
        req.add("messages", messages);

        if (body.has("tools")) {
            JsonArray tools = new JsonArray();
            for (JsonElement te : body.getAsJsonArray("tools")) {
                JsonObject t = te.getAsJsonObject();
                if (!t.has("functionDeclarations")) continue;
                for (JsonElement de : t.getAsJsonArray("functionDeclarations")) {
                    JsonObject d = de.getAsJsonObject();
                    JsonObject tool = new JsonObject();
                    tool.addProperty("name", d.get("name").getAsString());
                    if (d.has("description")) tool.addProperty("description", d.get("description").getAsString());
                    JsonObject schema = d.has("parameters") ? d.getAsJsonObject("parameters").deepCopy() : new JsonObject();
                    if (!schema.has("type")) schema.addProperty("type", "object");
                    tool.add("input_schema", schema);
                    tools.add(tool);
                }
            }
            if (!tools.isEmpty()) req.add("tools", tools);
        }
        return req;
    }

    private static JsonObject text(String t) {
        JsonObject b = new JsonObject();
        b.addProperty("type", "text");
        b.addProperty("text", t);
        return b;
    }

    private static JsonObject ephemeral() {
        JsonObject c = new JsonObject();
        c.addProperty("type", "ephemeral");
        return c;
    }

    // ------------------------------------------------------------------
    // Claude 形式 → Gemini 形式
    // ------------------------------------------------------------------

    private static JsonObject parse(HttpResponse<String> res) {
        JsonObject json;
        try {
            json = JsonParser.parseString(res.body()).getAsJsonObject();
        } catch (Exception e) {
            throw new CompletionException(new GeminiClient.GeminiException("HTTP " + res.statusCode() + "（返事を読めませんでした）"));
        }
        if (res.statusCode() != 200 || json.has("error")) {
            String msg = "HTTP " + res.statusCode();
            if (json.has("error") && json.get("error").isJsonObject() && json.getAsJsonObject("error").has("message")) {
                msg += ": " + json.getAsJsonObject("error").get("message").getAsString();
            }
            throw new CompletionException(new GeminiClient.GeminiException(msg));
        }
        if (json.has("usage")) {
            JsonObject u = json.getAsJsonObject("usage");
            CallAI.LOGGER.info("[Call AI] Claude usage: input {} / cache read {} / cache write {} / output {}",
                    num(u, "input_tokens"), num(u, "cache_read_input_tokens"), num(u, "cache_creation_input_tokens"),
                    num(u, "output_tokens"));
        }
        JsonArray content = json.has("content") && json.get("content").isJsonArray() ? json.getAsJsonArray("content") : new JsonArray();
        JsonArray calls = new JsonArray();
        StringBuilder text = new StringBuilder();
        boolean tools = false;
        for (JsonElement be : content) {
            if (!be.isJsonObject()) continue;
            JsonObject b = be.getAsJsonObject();
            String type = b.has("type") ? b.get("type").getAsString() : "";
            if (type.equals("text")) {
                text.append(b.get("text").getAsString());
            } else if (type.equals("tool_use")) {
                tools = true;
                JsonObject fc = new JsonObject();
                fc.addProperty("name", b.get("name").getAsString());
                fc.add("args", b.has("input") && b.get("input").isJsonObject() ? b.get("input") : new JsonObject());
                fc.addProperty("id", b.get("id").getAsString());
                JsonObject p = new JsonObject();
                p.add("functionCall", fc);
                calls.add(p);
            }
        }
        JsonArray parts = new JsonArray();
        if (text.length() > 0) {
            JsonObject p = new JsonObject();
            p.addProperty("text", text.toString().trim());
            parts.add(p);
        }
        parts.addAll(calls);
        if (tools) {
            // ツールを使う時は、Claude が返した形をそのまま次に送り返す（考えた内容の署名を消さないため）
            JsonObject p = new JsonObject();
            p.add("_claude", content.deepCopy());
            parts.add(p);
        }
        JsonObject c = new JsonObject();
        c.addProperty("role", "model");
        c.add("parts", parts);
        JsonObject candidate = new JsonObject();
        candidate.add("content", c);
        if (json.has("stop_reason") && !json.get("stop_reason").isJsonNull()) {
            candidate.addProperty("finishReason", json.get("stop_reason").getAsString());
        }
        return candidate;
    }

    private static long num(JsonObject o, String k) {
        return o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsLong() : 0;
    }
}
