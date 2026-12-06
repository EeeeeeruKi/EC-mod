package com.eeeeeeruki.minecrafttweak.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.function.Consumer;

/**
 * 意見箱: バグ報告と意見を、Minecraft の中だけでやりとりする（外のサービスは使わない）。
 * - 送った人のパソコン: config/minecrafttweak/feedback/sent/ に1件ずつ JSON で残る。
 * - ほかの人のサーバーに入っていて、そこにこのMODがあれば、サーバーにも届けて
 *   サーバーの config/minecrafttweak/feedback/inbox/ に残す（届いたらOPにチャットで知らせる）。
 * - インターネットにつながっていれば、作者の受け取り口（Google フォーム）にも送る。
 *   受け取り口のアドレスは EC-mod の feedback.json に書いておき、ここで読む（作り直しても MOD はそのまま）。
 * どちらもゲームの「意見箱」→「一覧」で見られる。
 */
public final class Feedback {
    private Feedback() {
    }

    public static final int MAX_SUBJECT = 100, MAX_BODY = 2000, MAX_PACKET = 16 * 1024, MAX_LIST = 200;
    /** サーバーへ届けるときの印（チャットの画像の送り道を借りる。画像の説明には使わない形） */
    public static final String UPLOAD_CAPTION = "@feedback";
    /** 続けて送れるまでの時間（いたずらで何回も送られないように） */
    public static final long COOLDOWN_MS = 60_000;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static volatile long lastSent;
    private static final String CONFIG_URL = "https://raw.githubusercontent.com/EeeeeeruKi/EC-mod/main/feedback.json";
    private static final ExecutorService WORKER = Workers.pool("minEcraft twEEk feedback", 1);
    private static volatile JsonObject config;

    /** 作者の受け取り口に送った結果 */
    public enum Online { SENT, NOT_READY, FAILED }

    public enum Kind {
        BUG("bug"), IDEA("idea");
        public final String id;

        Kind(String id) {
            this.id = id;
        }

        public static Kind of(String id) {
            return "idea".equals(id) ? IDEA : BUG;
        }
    }

    public enum Box {
        SENT("sent"), INBOX("inbox");
        public final String folder;

        Box(String folder) {
            this.folder = folder;
        }
    }

    /** 1件の報告。from は、サーバーに届いたものだけ送った人の名前が入る。 */
    public static final class Entry {
        public final String time, kind, subject, body, env, from;

        public Entry(String time, String kind, String subject, String body, String env, String from) {
            this.time = time;
            this.kind = kind;
            this.subject = subject;
            this.body = body;
            this.env = env;
            this.from = from;
        }

        JsonObject json() {
            JsonObject o = new JsonObject();
            o.addProperty("time", time);
            o.addProperty("kind", kind);
            o.addProperty("subject", subject);
            o.addProperty("body", body);
            o.addProperty("env", env);
            if (from != null) {
                o.addProperty("from", from);
            }
            return o;
        }

        static Entry of(JsonObject o) {
            return new Entry(str(o, "time"), Kind.of(str(o, "kind")).id, cut(str(o, "subject"), MAX_SUBJECT),
                    cut(str(o, "body"), MAX_BODY), cut(str(o, "env"), 200), o.has("from") ? cut(str(o, "from"), 40) : null);
        }
    }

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

    public static Path dir() {
//#if FABRIC
        Path config = com.eeeeeeruki.minecrafttweak.platform.Platform.configDir();
//#elif LEGACY
        Path config = net.minecraftforge.fml.common.Loader.instance().getConfigDir().toPath();
//#elif NEOFORGE
        Path config = net.neoforged.fml.loading.FMLPaths.CONFIGDIR.get();
//#else
        Path config = net.minecraftforge.fml.loading.FMLPaths.CONFIGDIR.get();
//#endif
        return config.resolve("minecrafttweak").resolve("feedback");
    }

    public static long cooldownLeftMs() {
        return Math.max(0, lastSent + COOLDOWN_MS - System.currentTimeMillis());
    }

    /** 送った人のパソコンに残す。サーバーへ届けるための中身（JSON）を返す。 */
    public static byte[] saveSent(Kind kind, String subject, String body) throws IOException {
        Entry e = new Entry(now(), kind.id, cut(subject.trim(), MAX_SUBJECT), cut(body.trim(), MAX_BODY), environment(), null);
        write(Box.SENT, e);
        lastSent = System.currentTimeMillis();
        return e.json().toString().getBytes(StandardCharsets.UTF_8);
    }

    /** サーバー: 届いた中身を、送った人の名前とサーバーの時刻を付けて inbox に残す。おかしな中身なら null。 */
    public static Entry receive(byte[] data, String from) {
        if (data == null || data.length == 0 || data.length > MAX_PACKET) {
            return null;
        }
        try {
            Entry e = Entry.of(new JsonParser().parse(new String(data, StandardCharsets.UTF_8)).getAsJsonObject());
            if (e.subject.trim().isEmpty() || e.body.trim().isEmpty()) {
                return null;
            }
            e = new Entry(now(), e.kind, e.subject, e.body, e.env, from);
            write(Box.INBOX, e);
            return e;
        } catch (Exception ex) {
            return null;
        }
    }

    /** 新しい順。多すぎるときは新しい MAX_LIST 件だけ読む（メモリの方針）。 */
    public static List<Entry> list(Box box) {
        List<Path> files = new ArrayList<>();
        Path d = dir().resolve(box.folder);
        if (Files.isDirectory(d)) {
            try (DirectoryStream<Path> ds = Files.newDirectoryStream(d, "*.json")) {
                for (Path p : ds) {
                    files.add(p);
                }
            } catch (IOException ignored) {
            }
        }
        files.sort((a, b) -> b.getFileName().toString().compareTo(a.getFileName().toString()));
        List<Entry> out = new ArrayList<>();
        for (Path p : files) {
            if (out.size() >= MAX_LIST) {
                break;
            }
            try {
                String text = new String(Files.readAllBytes(p), StandardCharsets.UTF_8);
                out.add(Entry.of(new JsonParser().parse(text).getAsJsonObject()));
            } catch (Exception ignored) {
                // 壊れたファイルは飛ばす
            }
        }
        return out;
    }

    private static void write(Box box, Entry e) throws IOException {
        Path d = dir().resolve(box.folder);
        Files.createDirectories(d);
        String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss").format(new Date());
        Path file = d.resolve(stamp + "-" + e.kind + ".json");
        for (int i = 2; Files.exists(file); i++) {
            file = d.resolve(stamp + "-" + e.kind + "-" + i + ".json");
        }
        Files.write(file, GSON.toJson(e.json()).getBytes(StandardCharsets.UTF_8));
    }

    private static String now() {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm").format(new Date());
    }

    private static String str(JsonObject o, String key) {
        return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsString() : "";
    }

    private static String cut(String s, int max) {
        return s.length() > max ? s.substring(0, max) : s;
    }

    /** 作者の受け取り口に、別のスレッドで送る。done も別のスレッドで呼ばれる。 */
    public static void sendOnline(byte[] json, Consumer<Online> done) {
        WORKER.execute(() -> {
            Online r;
            try {
                r = post(Entry.of(new JsonParser().parse(new String(json, StandardCharsets.UTF_8)).getAsJsonObject()));
            } catch (Throwable t) {
                config = null; // 次は読み直す
                r = Online.FAILED;
            }
            done.accept(r);
        });
    }

    private static Online post(Entry e) throws Exception {
        JsonObject c = config;
        if (c == null) {
            c = new JsonParser().parse(new String(request(CONFIG_URL, null), StandardCharsets.UTF_8)).getAsJsonObject();
            config = c;
        }
        if (!c.has("form") || c.get("form").getAsString().isEmpty()) {
            return Online.NOT_READY;
        }
        StringBuilder form = new StringBuilder();
        field(form, c, "type", "bug".equals(e.kind) ? text(c, "bug_label", "バグ報告") : text(c, "idea_label", "意見"));
        field(form, c, "subject", e.subject);
        field(form, c, "body", e.body);
        field(form, c, "env", e.env);
        request(c.get("form").getAsString(), form.toString().getBytes(StandardCharsets.UTF_8));
        return Online.SENT;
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

    /** post が null なら GET、そうでなければフォームの形で POST する。返事の中身を返す（64KB まで）。 */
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
                throw new IOException("HTTP " + code);
            }
            try (InputStream in = con.getInputStream()) {
                ByteArrayOutputStream buf = new ByteArrayOutputStream();
                byte[] tmp = new byte[8192];
                int n;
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
