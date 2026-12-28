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

    /** アドバイザーツール（ベータ） */
    public static final String ADVISOR_BETA = "advisor-tool-2026-03-01";
    /** /ai advisor の候補 */
    public static final java.util.List<String> ADVISOR_SUGGESTIONS = java.util.List.of(
            "off", "claude-opus-5-6", "claude-opus-5-5", "claude-sonnet-5-5", "claude-opus-4-8", "claude-fable-5-1");

    /** アドバイザーのモデル。使わないなら空文字 */
    public static String advisorModel() {
        String m = GeminiConfig.ADVISOR_MODEL.get().trim();
        return m.isEmpty() || m.equalsIgnoreCase("off") ? "" : m;
    }

    /** アドバイザーを使う時に、AIへの指示に足す説明 */
    public static String advisorAddendum() {
        return "\n\n【相談】advisor ツールで、あなたより賢いAIに相談できます（入力はいりません。ここまでの会話がそのまま渡されます）。"
                + "コマンドを2つ以上使う頼みごと、やり方がはっきりしない時、調べた結果がまとまらない時、失敗が続いた時だけ、作業を始める前に使ってください。"
                + "あいさつ・雑談・すぐに答えられる質問では使わないでください。"
                + "もらった助言は大事にして、返事はいつもどおり短く書いてください。"
                + "（アドバイザーへ: 助言は日本語で、要点だけを150字以内で書いてください。）";
    }

    public static CompletableFuture<JsonObject> call(String baseUrl, String apiKey, String model, JsonObject body,
                                                     int timeoutSeconds) {
        return call(baseUrl, apiKey, model, body, timeoutSeconds, false);
    }

    public static CompletableFuture<JsonObject> call(String baseUrl, String apiKey, String model, JsonObject body,
                                                     int timeoutSeconds, boolean advisor) {
        return call(baseUrl, apiKey, model, body, timeoutSeconds, advisor, null);
    }

    /** compact が null でなければ、会話の圧縮（純正の機能）を使います */
    public static CompletableFuture<JsonObject> call(String baseUrl, String apiKey, String model, JsonObject body,
                                                     int timeoutSeconds, boolean advisor, JsonObject compact) {
        if (apiKey == null || apiKey.isBlank()) {
            return CompletableFuture.failedFuture(new GeminiClient.GeminiException(
                    "Claude のAPIキーが設定されていません（/ai key server claude <キー>、自分のキーなら /ai key set claude <キー>）"));
        }
        String adv = advisor ? advisorModel() : "";
        JsonObject req = convert(model, body);
        if (!adv.isEmpty()) addAdvisor(req, adv);
        if (compact != null) addCompact(req, compact);
        String url = baseUrl == null || baseUrl.isBlank() ? DEFAULT_URL : baseUrl.trim();
        while (url.endsWith("/")) url = url.substring(0, url.length() - 1);
        if (url.endsWith("/v1")) url = url.substring(0, url.length() - 3);
        if (!url.endsWith("/v1/messages")) url = url + "/v1/messages";
        final String u = url;
        CompletableFuture<JsonObject> sent = send(u, apiKey.trim(), req, timeoutSeconds, 0);
        if (!adv.isEmpty()) {
            // モデルの組み合わせが使えないなど、アドバイザーのせいで断られたら、アドバイザーなしで送り直す
            sent = sent.exceptionallyCompose(err -> {
                Throwable e = GeminiClient.unwrap(err);
                String msg = e.getMessage() == null ? "" : e.getMessage();
                if (msg.startsWith("HTTP 400") && msg.toLowerCase(java.util.Locale.ROOT).contains("advisor")) {
                    CallAI.LOGGER.warn("[Call AI] アドバイザー（{}）が使えなかったので、相談なしで送り直します: {}", adv, msg);
                    JsonObject again = convert(model, body);
                    if (compact != null) addCompact(again, compact);
                    return send(u, apiKey.trim(), again, timeoutSeconds, 0);
                }
                return CompletableFuture.failedFuture(e);
            });
        }
        if (compact != null) {
            // モデルが対応していないなど、圧縮のせいで断られたら、圧縮なしで送り直す
            sent = sent.exceptionallyCompose(err -> {
                Throwable e = GeminiClient.unwrap(err);
                String msg = e.getMessage() == null ? "" : e.getMessage();
                String low = msg.toLowerCase(java.util.Locale.ROOT);
                if (msg.startsWith("HTTP 400") && (low.contains("compact") || low.contains("context_management"))) {
                    CallAI.LOGGER.warn("[Call AI] Claude の会話の圧縮が使えなかったので、圧縮なしで送り直します: {}", msg);
                    JsonObject again = convert(model, body);
                    if (!adv.isEmpty()) addAdvisor(again, adv);
                    return send(u, apiKey.trim(), again, timeoutSeconds, 0);
                }
                return CompletableFuture.failedFuture(e);
            });
        }
        return sent.thenApply(ClaudeClient::toCandidate);
    }

    private static void addAdvisor(JsonObject req, String advisorModel) {
        JsonObject tool = new JsonObject();
        tool.addProperty("type", "advisor_20260301");
        tool.addProperty("name", "advisor");
        tool.addProperty("model", advisorModel);
        tool.addProperty("max_uses", GeminiConfig.ADVISOR_MAX_USES.get());
        tool.addProperty("max_tokens", GeminiConfig.ADVISOR_MAX_TOKENS.get());
        JsonArray tools = req.has("tools") ? req.getAsJsonArray("tools") : new JsonArray();
        tools.add(tool);
        req.add("tools", tools);
    }

    private static void addCompact(JsonObject req, JsonObject edit) {
        JsonArray edits = new JsonArray();
        edits.add(edit.deepCopy());
        JsonObject cm = new JsonObject();
        cm.add("edits", edits);
        req.add("context_management", cm);
    }

    /** 送って、返事（Claude の形のまま）を受け取ります。pause_turn で止まったら続きを頼みます */
    private static CompletableFuture<JsonObject> send(String url, String apiKey, JsonObject req, int timeoutSeconds, int pauses) {
        String json = req.toString();
        HttpRequest.Builder rb = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(timeoutSeconds))
                .header("content-type", "application/json; charset=utf-8")
                .header("x-api-key", apiKey)
                .header("anthropic-version", "2023-06-01");
        // アドバイザーを使う時や、会話にアドバイザーの記録が残っている時はベータのヘッダーがいる
        java.util.List<String> betas = new java.util.ArrayList<>();
        if (json.contains("\"advisor_20260301\"") || json.contains("\"advisor_tool_result\"")) betas.add(ADVISOR_BETA);
        // 会話の圧縮を使う時や、会話に圧縮の記録が残っている時もベータのヘッダーがいる
        if (json.contains("\"compact_20260112\"") || json.contains("\"compaction\"")) betas.add(Compact.BETA);
        if (!betas.isEmpty()) rb.header("anthropic-beta", String.join(",", betas));
        HttpRequest r = rb.POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8)).build();
        return HTTP.sendAsync(r, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
                .thenApply(ClaudeClient::read)
                .thenCompose(res -> {
                    String stop = res.has("stop_reason") && !res.get("stop_reason").isJsonNull()
                            ? res.get("stop_reason").getAsString() : "";
                    if (!stop.equals("pause_turn") || pauses >= 3) return CompletableFuture.completedFuture(res);
                    // アドバイザーの相談の途中で止まった：そのままの返事を付けて送り直すと続きが返ってくる
                    JsonArray content = res.has("content") && res.get("content").isJsonArray()
                            ? res.getAsJsonArray("content") : new JsonArray();
                    JsonObject req2 = req.deepCopy();
                    JsonObject asst = new JsonObject();
                    asst.addProperty("role", "assistant");
                    asst.add("content", content.deepCopy());
                    req2.getAsJsonArray("messages").add(asst);
                    return send(url, apiKey, req2, timeoutSeconds, pauses + 1).thenApply(next -> {
                        // 止まる前と後の返事を1つにまとめる
                        JsonArray merged = content.deepCopy();
                        if (next.has("content") && next.get("content").isJsonArray()) merged.addAll(next.getAsJsonArray("content"));
                        next.add("content", merged);
                        Usage.merge(res, next);
                        return next;
                    });
                });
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

    /** 返事を読んで、エラーなら例外にします。使ったトークン数もログに出します */
    private static JsonObject read(HttpResponse<String> res) {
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
            json.add(Usage.KEY, Usage.claude(u));
            CallAI.LOGGER.info("[Call AI] Claude usage: input {} / cache read {} / cache write {} / output {}",
                    num(u, "input_tokens"), num(u, "cache_read_input_tokens"), num(u, "cache_creation_input_tokens"),
                    num(u, "output_tokens"));
            if (u.has("iterations") && u.get("iterations").isJsonArray()) {
                for (JsonElement ie : u.getAsJsonArray("iterations")) {
                    if (!ie.isJsonObject()) continue;
                    JsonObject it = ie.getAsJsonObject();
                    String itType = it.has("type") ? it.get("type").getAsString() : "";
                    if (itType.equals("compaction")) {
                        CallAI.LOGGER.info("[Call AI] Claude が会話を圧縮しました: input {} / output {}",
                                num(it, "input_tokens"), num(it, "output_tokens"));
                        continue;
                    }
                    if (!"advisor_message".equals(itType)) continue;
                    CallAI.LOGGER.info("[Call AI] アドバイザーに相談しました（{}）: input {} / cache read {} / output {}",
                            it.has("model") ? it.get("model").getAsString() : "?",
                            num(it, "input_tokens"), num(it, "cache_read_input_tokens"), num(it, "output_tokens"));
                }
            }
        }
        return json;
    }

    /** Claude の返事を Gemini 形式の candidate に直します */
    private static JsonObject toCandidate(JsonObject json) {
        JsonArray content = json.has("content") && json.get("content").isJsonArray() ? json.getAsJsonArray("content") : new JsonArray();
        JsonArray calls = new JsonArray();
        StringBuilder text = new StringBuilder();
        boolean tools = false;
        String compacted = null;
        String advised = null;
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
            } else if (type.equals("server_tool_use") || type.equals("advisor_tool_result")) {
                // アドバイザーの記録も、そのまま送り返す
                tools = true;
                if (type.equals("advisor_tool_result")) {
                    boolean failed = b.has("content") && b.get("content").isJsonObject() && b.getAsJsonObject("content").has("error_code");
                    advised = failed ? "失敗" : "成功";
                }
            } else if (type.equals("compaction")) {
                // 会話の圧縮（純正の機能）：要約を拾う。この話しかけの続きでは、この記録を送り返す
                tools = true;
                if (b.has("content") && b.get("content").isJsonPrimitive()) compacted = Compact.clean(b.get("content").getAsString());
                else CallAI.LOGGER.warn("[Call AI] Claude が会話を圧縮しようとしましたが、要約がありませんでした");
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
            // ツールを使う時は、Claude が返した形をそのまま次に送り返す（考えた内容の署名やアドバイザーの記録を消さないため）
            JsonObject p = new JsonObject();
            p.add("_claude", content.deepCopy());
            parts.add(p);
        }
        JsonObject c = new JsonObject();
        c.addProperty("role", "model");
        c.add("parts", parts);
        JsonObject candidate = new JsonObject();
        candidate.add("content", c);
        if (compacted != null && !compacted.isEmpty()) candidate.addProperty("_compacted", compacted);
        if (advised != null) candidate.addProperty("_advised", advised);
        if (json.has(Usage.KEY)) candidate.add(Usage.KEY, json.get(Usage.KEY));
        if (json.has("usage") && json.get("usage").isJsonObject()) {
            JsonObject u = json.getAsJsonObject("usage");
            candidate.addProperty("_inputTokens", num(u, "input_tokens") + num(u, "cache_read_input_tokens")
                    + num(u, "cache_creation_input_tokens"));
        }
        if (json.has("stop_reason") && !json.get("stop_reason").isJsonNull()) {
            candidate.addProperty("finishReason", json.get("stop_reason").getAsString());
        }
        return candidate;
    }

    private static long num(JsonObject o, String k) {
        return o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsLong() : 0;
    }
}
