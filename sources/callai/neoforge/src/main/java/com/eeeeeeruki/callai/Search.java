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
import java.util.regex.Pattern;

/**
 * Web検索（Tavily）。AIが知らないことや最新のことを聞かれた時に調べます。
 * ふつうのモードは web_search ツールで、かんたんモードは返事の [検索: 〜] という目印で使います。
 */
public final class Search {
    public static final String TOOL_NAME = "web_search";
    private static final String ENDPOINT = "https://api.tavily.com/search";
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    /** かんたんモードの目印 [検索: 〜]（書きまちがいも少し許す） */
    public static final Pattern TAG = Pattern.compile(
            "[\\[［【]\\s*(?:検索|調べる|search)\\s*[:：]\\s*([^\\]］】]+)[\\]］】]", Pattern.CASE_INSENSITIVE);

    private Search() {}

    public static boolean available() {
        return available(KeyStore.serverKey("search"));
    }

    /** このキーで検索できるか（key は話しかけた人が使う Tavily のキー） */
    public static boolean available(String key) {
        return GeminiConfig.SEARCH_ENABLED.get() && key != null && !key.isBlank();
    }

    /** low = 最新のことだけ、normal = 知らないことも、high = 少しでも自信がなければ調べる */
    private static String frequency() {
        String f = GeminiConfig.SEARCH_FREQUENCY.get().trim().toLowerCase(java.util.Locale.ROOT);
        return f.equals("low") || f.equals("normal") ? f : "high";
    }

    public static String toolAddendum() {
        String when = switch (frequency()) {
            case "low" -> "最新の情報（アップデート・ニュース・値段など）を聞かれた時だけ";
            case "normal" -> "最新の情報（アップデート・ニュース・値段など）や、あなたが知らないことを聞かれた時は";
            default -> "最新の情報、マイクラのバージョンごとの違い・modの中身・レシピや数値、実在の人や物、"
                    + "あなたが少しでも自信がないこと、まちがえると困ることを聞かれた時は、知っているつもりでも";
        };
        String skip = frequency().equals("high")
                ? "あいさつや雑談だけは調べなくていいです。迷ったら調べてください。"
                : "マイクラの基本的な遊び方など、知っていることは調べなくていいです。";
        return "\n\n【調べる】" + when + "、web_search ツールで調べてから答えてください。" + skip
                + "見つからなかった時は、言葉や言語を変えてもう一度調べてください。答えが見つかったら、それ以上は調べないでください。"
                + "調べた時は、見たサイトの名前を短く添えてください。";
    }

    public static String tagAddendum() {
        String when = switch (frequency()) {
            case "low" -> "最新のことを聞かれた時だけ";
            case "normal" -> "知らないことや最新のことを聞かれた時だけ";
            default -> "あいさつや雑談でなければ、少しでも自信がない時は";
        };
        return "\n【調べる】" + when + "、返事の代わりに [検索: 調べる言葉] とだけ書く。"
                + "検索の結果が届いたら、それを使って答える。目的のことが見つからなかったら、あきらめずに言葉を変えたり英語にしたりして、もう一度 [検索: 〜] と書く。\n";
    }

    public static JsonObject declaration() {
        JsonObject q = new JsonObject();
        q.addProperty("type", "string");
        q.addProperty("description", "検索する言葉（例: マインクラフト 最新アップデート 内容）");
        JsonObject props = new JsonObject();
        props.add("query", q);
        JsonArray required = new JsonArray();
        required.add("query");
        JsonObject params = new JsonObject();
        params.addProperty("type", "object");
        params.add("properties", props);
        params.add("required", required);
        JsonObject fn = new JsonObject();
        fn.addProperty("name", TOOL_NAME);
        fn.addProperty("description", "Webを検索して、最新の情報や知らないことを調べる。");
        fn.add("parameters", params);
        return fn;
    }

    /** 検索して、AIに渡す結果（success と output）を返します。失敗しても例外にはしません */
    public static CompletableFuture<JsonObject> run(String query) {
        return run(query, KeyStore.serverKey("search"));
    }

    public static CompletableFuture<JsonObject> run(String query, String apiKey) {
        String q = query == null ? "" : query.trim();
        if (q.length() > 300) q = q.substring(0, 300);
        if (q.isEmpty()) return CompletableFuture.completedFuture(result(false, "検索する言葉が空です。"));
        if (!available(apiKey)) return CompletableFuture.completedFuture(result(false, "このサーバーでは検索が使えません。"));

        JsonObject body = new JsonObject();
        body.addProperty("query", q);
        body.addProperty("search_depth", "basic");
        body.addProperty("max_results", Saver.searchResults());
        body.addProperty("topic", "general");
        HttpRequest req = HttpRequest.newBuilder(URI.create(ENDPOINT))
                .timeout(Duration.ofSeconds(30))
                .header("Content-Type", "application/json; charset=utf-8")
                .header("Authorization", "Bearer " + (apiKey == null ? "" : apiKey.trim()))
                .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8))
                .build();
        final String query0 = q;
        return HTTP.sendAsync(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
                .thenApply(res -> parse(query0, res))
                .exceptionally(err -> {
                    CallAI.LOGGER.warn("Tavily search failed: {}", err.toString());
                    return result(false, "検索サーバーにつながりませんでした。");
                });
    }

    /** URL は長いので、サイトの名前だけをAIに渡す */
    static String site(String url) {
        try {
            String h = URI.create(url).getHost();
            return h == null ? "" : h.startsWith("www.") ? h.substring(4) : h;
        } catch (Exception e) {
            return "";
        }
    }

    private static JsonObject parse(String query, HttpResponse<String> res) {
        if (res.statusCode() != 200) {
            CallAI.LOGGER.warn("Tavily search failed: HTTP {} {}", res.statusCode(),
                    res.body().length() > 300 ? res.body().substring(0, 300) : res.body());
            String why = switch (res.statusCode()) {
                case 401 -> "検索のAPIキーが正しくありません。";
                case 429 -> "検索の回数が多すぎます。少し待ってください。";
                case 432, 433 -> "検索のクレジット（回数）を使い切りました。";
                default -> "検索に失敗しました（HTTP " + res.statusCode() + "）。";
            };
            return result(false, why);
        }
        try {
            JsonObject json = JsonParser.parseString(res.body()).getAsJsonObject();
            StringBuilder sb = new StringBuilder("「").append(query).append("」の検索結果:");
            if (json.has("answer") && json.get("answer").isJsonPrimitive()) {
                sb.append("\nまとめ: ").append(json.get("answer").getAsString());
            }
            int n = 0;
            if (json.has("results") && json.get("results").isJsonArray()) {
                for (JsonElement e : json.getAsJsonArray("results")) {
                    if (!e.isJsonObject()) continue;
                    JsonObject r = e.getAsJsonObject();
                    String title = r.has("title") ? r.get("title").getAsString() : "";
                    String url = r.has("url") ? r.get("url").getAsString() : "";
                    String content = r.has("content") ? r.get("content").getAsString().replace("\n", " ") : "";
                    if (content.length() > Saver.snippet()) content = content.substring(0, Saver.snippet()) + "…";
                    n++;
                    sb.append("\n").append(n).append(". ").append(title).append("（").append(site(url)).append("）\n   ").append(content);
                }
            }
            if (n == 0) sb.append("\n見つかりませんでした。別の言葉や英語で、もう一度調べてみてください。");
            return result(true, sb.toString());
        } catch (Exception e) {
            return result(false, "検索の結果を読めませんでした。");
        }
    }

    private static JsonObject result(boolean ok, String output) {
        JsonObject r = new JsonObject();
        r.addProperty("success", ok);
        r.addProperty("output", output);
        return r;
    }
}
