package com.eeeeeeruki.minecrafttweak.core;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.function.Consumer;

/**
 * 意見箱: バグ報告と意見を、ゲームの中から送る。
 * 送り先（Google フォーム）は EC-mod の feedback.json に書いておき、ここで読む。
 * なので、送り先を作り直しても MOD を作り直さなくていい。
 * 送るもの: 種類・件名・内容と、このMODと Minecraft の版（プレイヤー名やワールドの情報は送らない）。
 */
public final class Feedback {
    private Feedback() {
    }

    public static final int MAX_SUBJECT = 100, MAX_BODY = 2000;
    private static final String CONFIG_URL = "https://raw.githubusercontent.com/EeeeeeruKi/EC-mod/main/feedback.json";
    /** 続けて送れるまでの時間（いたずらで何回も送られないように） */
    private static final long COOLDOWN_MS = 60_000;

    private static final ExecutorService WORKER = Workers.pool("minEcraft twEEk feedback", 1);
    private static volatile JsonObject config;
    private static volatile long lastSent;

    public enum Kind {
        BUG("bug"), IDEA("idea");
        public final String id;

        Kind(String id) {
            this.id = id;
        }
    }

    public enum Result { SENT, NOT_READY, FAILED, TOO_SOON, EMPTY }

    /** 送るときに一緒に付ける版の情報 */
    public static String environment() {
        String loader;
//#if FABRIC
        loader = "Fabric";
//#elif NEOFORGE
        loader = "NeoForge";
//#else
        loader = "Forge";
//#endif
        return "minEcraft twEEk @@MOD_VERSION@@ / " + loader + " @@MC_VERSION@@";
    }

    public static long cooldownLeftMs() {
        return Math.max(0, lastSent + COOLDOWN_MS - System.currentTimeMillis());
    }

    /** 別のスレッドで送り、終わったら done を呼ぶ（done も別のスレッドで呼ばれる） */
    public static void send(Kind kind, String subject, String body, Consumer<Result> done) {
        final String s = subject == null ? "" : subject.trim();
        final String b = body == null ? "" : body.trim();
        if (s.isEmpty() || b.isEmpty()) {
            done.accept(Result.EMPTY);
            return;
        }
        if (cooldownLeftMs() > 0) {
            done.accept(Result.TOO_SOON);
            return;
        }
        WORKER.execute(() -> {
            Result r;
            try {
                r = post(kind, cut(s, MAX_SUBJECT), cut(b, MAX_BODY));
            } catch (Throwable t) {
                config = null; // 次は読み直す
                r = Result.FAILED;
            }
            if (r == Result.SENT) {
                lastSent = System.currentTimeMillis();
            }
            done.accept(r);
        });
    }

    private static String cut(String s, int max) {
        return s.length() > max ? s.substring(0, max) : s;
    }

    private static Result post(Kind kind, String subject, String body) throws Exception {
        JsonObject c = config;
        if (c == null) {
            c = new JsonParser().parse(new String(request(CONFIG_URL, null), StandardCharsets.UTF_8)).getAsJsonObject();
            config = c;
        }
        if (!c.has("form") || c.get("form").getAsString().isEmpty()) {
            return Result.NOT_READY;
        }
        StringBuilder form = new StringBuilder();
        field(form, c, "type", kind == Kind.BUG ? text(c, "bug_label", "バグ報告") : text(c, "idea_label", "意見"));
        field(form, c, "subject", subject);
        field(form, c, "body", body);
        field(form, c, "env", environment());
        request(c.get("form").getAsString(), form.toString().getBytes(StandardCharsets.UTF_8));
        return Result.SENT;
    }

    private static String text(JsonObject c, String key, String fallback) {
        return c.has(key) ? c.get(key).getAsString() : fallback;
    }

    private static void field(StringBuilder out, JsonObject c, String key, String value) throws Exception {
        if (!c.has(key)) {
            return;
        }
        if (out.length() > 0) {
            out.append('&');
        }
        out.append(URLEncoder.encode(c.get(key).getAsString(), "UTF-8")).append('=').append(URLEncoder.encode(value, "UTF-8"));
    }

    /** post が null なら GET、そうでなければフォームの形で POST する。返事の中身を返す。 */
    private static byte[] request(String url, byte[] post) throws Exception {
        HttpURLConnection con = (HttpURLConnection) new URL(url).openConnection();
        try {
            con.setConnectTimeout(10_000);
            con.setReadTimeout(15_000);
            con.setRequestProperty("User-Agent", "minEcraft-twEEk");
            if (post != null) {
                con.setRequestMethod("POST");
                con.setDoOutput(true);
                con.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8");
                try (OutputStream out = con.getOutputStream()) {
                    out.write(post);
                }
            }
            int code = con.getResponseCode();
            if (code < 200 || code >= 400) {
                throw new java.io.IOException("HTTP " + code);
            }
            try (InputStream in = con.getInputStream()) {
                ByteArrayOutputStream buf = new ByteArrayOutputStream();
                byte[] tmp = new byte[8192];
                int n;
                // 返事は小さいはずなので、64KB までしか読まない（メモリの方針）
                while ((n = in.read(tmp)) > 0 && buf.size() < 65536) {
                    buf.write(tmp, 0, n);
                }
                return buf.toByteArray();
            }
        } finally {
            con.disconnect();
        }
    }
}
