//#file-if TEXTRA
package com.eeeeeeruki.minecrafttweak.client.textra;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** TexTra の Web API（OAuth2.0）。Minecraft のクラスは使わない。 */
public final class TextraClient {
    public static final String BASE = "https://mt-auto-minhon-mlt.ucri.jgn-x.jp";
    private static final String ENGINE = "generalNT_en_ja";
    /** 訳さずに残すもの: 書式（%s など。「50% chance」の「% c」は書式ではないので入れない）、色コード、{…}、Patchouli の $(…)、< >。 */
    private static final Pattern KEEP = Pattern.compile(
            "%(?:\\d+\\$)?[-+0#]*\\d*(?:\\.\\d+)?[a-zA-Z%]|§.|\\$\\([^)]*\\)|\\{[^{}]*\\}|<[^<>]*>");

    private final String base;
    private final String userId;
    private final String key;
    private final String secret;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(20)).build();
    private String token;

    public TextraClient(String base, String userId, String key, String secret) {
        this.base = base;
        this.userId = userId;
        this.key = key;
        this.secret = secret;
    }

    /** 改行のない文をまとめて訳す。行の数が合わないときは null。 */
    public List<String> translateLines(List<String> lines) throws IOException, InterruptedException {
        String text = translate(String.join("\n", lines));
        String[] out = text.replace("\r", "").split("\n", -1);
        if (out.length != lines.size()) {
            return null;
        }
        return new ArrayList<>(List.of(out));
    }

    public String translate(String text) throws IOException, InterruptedException {
        try {
            return request(text);
        } catch (Unauthorized e) {
            token = null; // 有効期限が切れたときは、認証を取り直して1回だけやり直す
            return request(text);
        }
    }

    private static final class Unauthorized extends IOException {
        Unauthorized(int status) {
            super("TexTra: HTTP " + status);
        }
    }

    private String request(String text) throws IOException, InterruptedException {
        if (token == null) {
            Map<String, String> auth = new LinkedHashMap<>();
            auth.put("grant_type", "client_credentials");
            auth.put("client_id", key);
            auth.put("client_secret", secret);
            JsonObject json = post("/oauth2/token.php", auth);
            if (!json.has("access_token")) {
                throw new IOException("TexTra: authentication failed");
            }
            token = json.get("access_token").getAsString();
        }
        Map<String, String> form = new LinkedHashMap<>();
        form.put("access_token", token);
        form.put("key", key);
        form.put("name", userId);
        form.put("api_name", "mt");
        form.put("api_param", ENGINE);
        form.put("type", "json");
        form.put("text", text);
        JsonObject json = post("/api/", form);
        try {
            return json.getAsJsonObject("resultset").getAsJsonObject("result").get("text").getAsString();
        } catch (RuntimeException e) {
            throw new IOException("TexTra: unexpected answer");
        }
    }

    private JsonObject post(String path, Map<String, String> form) throws IOException, InterruptedException {
        StringBuilder body = new StringBuilder();
        form.forEach((k, v) -> body.append(body.length() == 0 ? "" : "&").append(k).append('=')
                .append(URLEncoder.encode(v, StandardCharsets.UTF_8)));
        HttpRequest request = HttpRequest.newBuilder(URI.create(base + path)).timeout(Duration.ofSeconds(60))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(body.toString())).build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (response.statusCode() == 401) {
            throw new Unauthorized(response.statusCode());
        }
        if (response.statusCode() / 100 != 2) {
            throw new IOException("TexTra: HTTP " + response.statusCode());
        }
        try {
            return JsonParser.parseString(response.body()).getAsJsonObject();
        } catch (RuntimeException e) {
            throw new IOException("TexTra: unexpected answer");
        }
    }

    /** 残すものを {0} {1}… に置き換える。置き換えたものは kept に入る。 */
    public static String protect(String text, List<String> kept) {
        Matcher m = KEEP.matcher(text);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            m.appendReplacement(out, "{" + kept.size() + "}");
            kept.add(m.group());
        }
        m.appendTail(out);
        return out.toString();
    }

    /** 元に戻す。印が足りない・増えた・番号のない %s の順番が入れ替わったときは null（英語のままにする）。 */
    public static String restore(String translated, List<String> kept) {
        String fixed = translated.replace('｛', '{').replace('｝', '}');
        Matcher m = Pattern.compile("\\{\\s*(\\d+)\\s*\\}").matcher(fixed);
        StringBuilder out = new StringBuilder();
        boolean[] seen = new boolean[kept.size()];
        int lastOrdered = -1;
        int count = 0;
        while (m.find()) {
            int i;
            try {
                i = Integer.parseInt(m.group(1));
            } catch (NumberFormatException e) {
                return null;
            }
            if (i >= kept.size() || seen[i]) {
                return null;
            }
            String k = kept.get(i);
            if (k.startsWith("%") && !k.equals("%%") && !k.contains("$")) {
                if (i < lastOrdered) {
                    return null;
                }
                lastOrdered = i;
            }
            seen[i] = true;
            count++;
            m.appendReplacement(out, Matcher.quoteReplacement(k));
        }
        m.appendTail(out);
        return count == kept.size() ? out.toString() : null;
    }
}
