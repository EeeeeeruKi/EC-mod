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
import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * 意見箱: バグ報告と意見を、Minecraft の中だけでやりとりする（外のサービスは使わない）。
 * - 送った人のパソコン: config/minecrafttweak/feedback/sent/ に1件ずつ JSON で残る。
 * - ほかの人のサーバーに入っていて、そこにこのMODがあれば、サーバーにも届けて
 *   サーバーの config/minecrafttweak/feedback/inbox/ に残す（届いたらOPにチャットで知らせる）。
 * - インターネットにつながっていれば、作者の受け取り口（Google フォーム）にも送る。
 *   受け取り口のアドレスは EC-mod の feedback.json に書いておき、ここで読む（作り直しても MOD はそのまま）。
 *   フォームに届いたものは、作者の側で Discord に流す（Discord のアドレスは MOD には入れない）。
 * - 選んだときだけ、ログを mclo.gs に置いて、そのリンクを一緒に送る（LogShare）。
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

    /** ブラウザーに渡すアドレスの長さの上限（Windows で開けなくならないように） */
    private static final int MAX_QUERY = 6000;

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
        /** mclo.gs のリンク（なければ null） */
        public final String log;
        /** 送った人のファイルにだけある: ログを消すための鍵と、そのファイル */
        private String logToken;
        private Path file;

        public Entry(String time, String kind, String subject, String body, String env, String from, String log) {
            this.time = time;
            this.kind = kind;
            this.subject = subject;
            this.body = body;
            this.env = env;
            this.from = from;
            this.log = log;
        }

        public boolean canDeleteLog() {
            return log != null && logToken != null && file != null;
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
            if (log != null) {
                o.addProperty("log", log);
            }
            return o;
        }

        /** 1行で出すところに使う文字。改行などが混ざると、OPへの知らせやログで別の行に見せかけられる。 */
        private static String line(String s) {
            StringBuilder sb = new StringBuilder(s.length());
            for (int i = 0; i < s.length(); i++) {
                char c = s.charAt(i);
                sb.append(Character.isISOControl(c) || c == '\u2028' || c == '\u2029' || c == '§' ? ' ' : c);
            }
            return sb.toString();
        }

        static Entry of(JsonObject o) {
            String log = str(o, "log");
            return new Entry(str(o, "time"), Kind.of(str(o, "kind")).id, cut(line(str(o, "subject")), MAX_SUBJECT),
                    cut(str(o, "body"), MAX_BODY), cut(line(str(o, "env")), 200), o.has("from") ? cut(line(str(o, "from")), 40) : null,
                    LogShare.isLink(log) ? log : null);
        }
    }

    /** ほかの自作MODの報告のときは、そのMODの名前と版を先頭に付ける */
    public static String environment(AuthorMods.Mod mod) {
        return mod == null || mod.id.equals("minecrafttweak") ? environment()
                : mod.name + " " + mod.version + " / " + loader() + " @@MC_VERSION@@ / minEcraft twEEk @@MOD_VERSION@@";
    }

    /** 送るときに一緒に付ける版の情報 */
    public static String environment() {
        return "minEcraft twEEk @@MOD_VERSION@@ / " + loader() + " @@MC_VERSION@@";
    }

    private static String loader() {
        String loader;
//#if FABRIC
        loader = "Fabric";
//#elif NEOFORGE
        loader = "NeoForge";
//#else
        loader = "Forge";
//#endif
        return loader;
    }

    public static Path dir() {
        return configDir().resolve("minecrafttweak").resolve("feedback");
    }

    public static Path configDir() {
//#if FABRIC
        Path config = com.eeeeeeruki.minecrafttweak.platform.Platform.configDir();
//#elif LEGACY
        Path config = net.minecraftforge.fml.common.Loader.instance().getConfigDir().toPath();
//#elif NEOFORGE
        Path config = net.neoforged.fml.loading.FMLPaths.CONFIGDIR.get();
//#else
        Path config = net.minecraftforge.fml.loading.FMLPaths.CONFIGDIR.get();
//#endif
        return config;
    }

    public static long cooldownLeftMs() {
        return Math.max(0, lastSent + COOLDOWN_MS - System.currentTimeMillis());
    }

    /** 送っている途中のことを、画面に知らせる（どれも別のスレッドで呼ばれる） */
    public interface Progress {
        /** 保存できた。json はサーバーへ届ける中身。logFailed は、選んだログが付けられなかったとき。 */
        void saved(byte[] json, boolean logFailed);

        void saveFailed();

        void online(Online result);
    }

    /** ログを置く（選んだときだけ）→ 送った人のパソコンに残す → 作者に送る。 */
    public static void submit(Kind kind, AuthorMods.Mod mod, String subject, String body, LogShare.Source source,
                              Collection<String> playerNames, Progress progress) {
        lastSent = System.currentTimeMillis();
        String env = cut(environment(mod), 200);
        WORKER.execute(() -> {
            LogShare.Uploaded log = null;
            boolean logFailed = false;
            if (source != LogShare.Source.NONE) {
                try {
                    Path file = LogShare.find(source);
                    if (file == null) {
                        throw new IOException("log file not found");
                    }
                    log = LogShare.upload(file, playerNames, env);
                } catch (Throwable t) {
                    logFailed = true;
                }
            }
            Entry e = new Entry(now(), kind.id, cut(subject.trim(), MAX_SUBJECT), cut(body.trim(), MAX_BODY), env, null,
                    log == null ? null : log.url);
            e.logToken = log == null ? null : log.token;
            try {
                write(Box.SENT, e);
            } catch (Throwable t) {
                lastSent = 0;
                if (e.logToken != null) {
                    try {
                        LogShare.delete(log.id, e.logToken); // だれも使わないログを残さない
                    } catch (Throwable ignored) {
                        // 90日見られなければ mclo.gs 側で消える
                    }
                }
                progress.saveFailed();
                return;
            }
            progress.saved(e.json().toString().getBytes(StandardCharsets.UTF_8), logFailed);
            Online r;
            try {
                r = post(e);
            } catch (Throwable t) {
                config = null; // 次は読み直す
                r = Online.FAILED;
            }
            progress.online(r);
        });
    }

    /** 自分が置いたログを mclo.gs から消す。done は別のスレッドで呼ばれる。 */
    public static void deleteLog(Entry e, Consumer<Boolean> done) {
        WORKER.execute(() -> {
            boolean ok = false;
            try {
                LogShare.delete(e.log.substring(e.log.lastIndexOf('/') + 1), e.logToken);
                Entry rest = new Entry(e.time, e.kind, e.subject, e.body, e.env, e.from, null);
                Files.write(e.file, GSON.toJson(rest.json()).getBytes(StandardCharsets.UTF_8));
                ok = true;
            } catch (Throwable ignored) {
                // 消せなかったことを画面で知らせる
            }
            done.accept(ok);
        });
    }

    /**
     * ブラウザーで開く報告フォームのアドレス（書いた中身を入れておく）。まだ用意できていないときは null。
     * done は別のスレッドで呼ばれる。長すぎて入らないときは、内容を抜いて done の 2 つ目を true にする。
     */
    public static void siteUrl(Kind kind, AuthorMods.Mod mod, String subject, String body, BiConsumer<String, Boolean> done) {
        String env = cut(environment(mod), 200);
        WORKER.execute(() -> {
            String url = null;
            boolean cut = false;
            try {
                JsonObject site = site(config());
                if (site != null) {
                    StringBuilder q = new StringBuilder("usp=pp_url");
                    siteFields(q, site, kind.id, env, subject.trim(), body.trim());
                    if (q.length() > MAX_QUERY) {
                        q = new StringBuilder("usp=pp_url");
                        siteFields(q, site, kind.id, env, subject.trim(), "");
                        cut = true;
                    }
                    url = site.get("form").getAsString() + "?" + q;
                }
            } catch (Throwable t) {
                config = null;
            }
            done.accept(url, cut);
        });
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
            e = new Entry(now(), e.kind, e.subject, e.body, e.env, from, e.log);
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
                JsonObject o = new JsonParser().parse(text).getAsJsonObject();
                Entry e = Entry.of(o);
                if (box == Box.SENT && o.has("log_token")) {
                    e.logToken = str(o, "log_token");
                    e.file = p;
                }
                out.add(e);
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
        JsonObject o = e.json();
        if (e.logToken != null) {
            o.addProperty("log_token", e.logToken); // このパソコンの中だけ。json() には入れない
        }
        Files.write(file, GSON.toJson(o).getBytes(StandardCharsets.UTF_8));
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

    private static JsonObject config() throws Exception {
        JsonObject c = config;
        if (c == null) {
            c = new JsonParser().parse(new String(request(CONFIG_URL, null), StandardCharsets.UTF_8)).getAsJsonObject();
            config = c;
        }
        return c;
    }

    /** 人がブラウザーで書くフォーム（feedback.json の site）。なければ null。 */
    private static JsonObject site(JsonObject c) {
        if (!c.has("site") || !c.get("site").isJsonObject()) {
            return null;
        }
        JsonObject s = c.getAsJsonObject("site");
        String form = text(s, "form", "");
        return form.startsWith("https://docs.google.com/forms/d/e/") && form.endsWith("/viewform") ? s : null;
    }

    /** 種類ごとに書く場所が分かれているフォームに合わせて入れる。件名や環境の欄がなければ、内容の中に書く。 */
    private static void siteFields(StringBuilder out, JsonObject s, String kind, String env, String subject, String body) throws Exception {
        String part = sitePart(kind, env);
        field(out, s, "type", text(s, part + "_label", ""));
        StringBuilder all = new StringBuilder();
        if (s.has(part + "_subject")) {
            field(out, s, part + "_subject", subject);
        } else {
            all.append("other".equals(part) ? ("bug".equals(kind) ? "[バグ報告] " : "[要望] ") : "").append(subject).append('\n');
        }
        field(out, s, part + "_body", all.append(body).append("\n\n環境: ").append(env).toString().trim());
    }

    private static String sitePart(String kind, String env) {
        return !env.startsWith("minEcraft twEEk ") ? "other" : "bug".equals(kind) ? "bug" : "idea";
    }

    private static String kindLabel(JsonObject c, String kind) {
        return "bug".equals(kind) ? text(c, "bug_label", "バグ報告") : text(c, "idea_label", "意見");
    }

    private static Online post(Entry e) throws Exception {
        JsonObject c = config();
        JsonObject site = site(c);
        if (site != null && site.has("direct") && site.get("direct").getAsBoolean()) {
            // ゲームからも、人が書くフォームと同じ所に送る（feedback.json で切りかえる）
            String part = sitePart(e.kind, e.env);
            StringBuilder q = new StringBuilder("fvv=1&pageHistory=")
                    .append(URLEncoder.encode(text(site, part + "_pages", "0"), "UTF-8"));
            siteFields(q, site, e.kind, e.env, e.subject, e.log == null ? e.body : e.body + "\n\nログ: " + e.log);
            String view = site.get("form").getAsString();
            request(view.substring(0, view.length() - "viewform".length()) + "formResponse", q.toString().getBytes(StandardCharsets.UTF_8));
            return Online.SENT;
        }
        if (!c.has("form") || c.get("form").getAsString().isEmpty()) {
            return Online.NOT_READY;
        }
        StringBuilder form = new StringBuilder();
        field(form, c, "type", kindLabel(c, e.kind));
        field(form, c, "subject", e.subject);
        field(form, c, "body", e.log == null ? e.body : e.body + "\n\nログ: " + e.log);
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
