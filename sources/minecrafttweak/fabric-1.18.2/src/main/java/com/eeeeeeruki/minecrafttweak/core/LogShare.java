package com.eeeeeeruki.minecrafttweak.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 意見箱に付けるログを、mclo.gs（Prism Launcher の「アップロード」と同じサービス）に置く。
 * 置く前に、このパソコンの中で個人の情報を消す（mclo.gs 側でも IP などは消されるが、それには頼らない）。
 */
public final class LogShare {
    private LogShare() {
    }

    public enum Source { NONE, LATEST, CRASH }

    /** 置いたログ。token は消すときに使う（作者にもサーバーにも送らない）。 */
    public static final class Uploaded {
        public final String id, url, token;

        Uploaded(String id, String url, String token) {
            this.id = id;
            this.url = url;
            this.token = token;
        }
    }

    private static final String API = "https://api.mclo.gs/1/log";
    private static final Pattern LINK = Pattern.compile("https://mclo\\.gs/[A-Za-z0-9]{1,32}");
    private static final Pattern ID = Pattern.compile("[A-Za-z0-9]{1,32}");
    /** mclo.gs の上限は 10MB・25000行。少し余らせる */
    private static final int MAX_BYTES = 8 * 1024 * 1024, HEAD_BYTES = 2 * 1024 * 1024, MAX_LINES = 24_000, HEAD_LINES = 6_000;

    public static boolean isLink(String s) {
        return s != null && LINK.matcher(s).matches();
    }

    private static Path gameDir() {
        return Feedback.configDir().toAbsolutePath().getParent();
    }

    /** ファイルの場所。なければ null。 */
    public static Path find(Source source) {
        if (source == Source.LATEST) {
            Path p = gameDir().resolve("logs").resolve("latest.log");
            return Files.isRegularFile(p) ? p : null;
        }
        if (source != Source.CRASH) {
            return null;
        }
        Path newest = null;
        long time = Long.MIN_VALUE;
        Path dir = gameDir().resolve("crash-reports");
        if (Files.isDirectory(dir)) {
            try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir, "crash-*.txt")) {
                for (Path p : ds) {
                    long t = Files.getLastModifiedTime(p).toMillis();
                    if (t > time) {
                        time = t;
                        newest = p;
                    }
                }
            } catch (IOException ignored) {
                // 読めないなら、ないのと同じ
            }
        }
        return newest;
    }

    /** 読んで、個人の情報を消して、mclo.gs に置く。 */
    static Uploaded upload(Path file, Collection<String> names, String environment) throws Exception {
        String text = limitLines(mask(read(file), names, System.getProperty("user.home", "")));
        JsonObject body = new JsonObject();
        body.addProperty("content", text);
        body.addProperty("source", "minEcraft twEEk");
        JsonObject env = new JsonObject();
        env.addProperty("key", "environment");
        env.addProperty("label", "Environment");
        env.addProperty("value", environment);
        JsonArray meta = new JsonArray();
        meta.add(env);
        body.add("metadata", meta);
        JsonObject r = call("POST", API, body.toString().getBytes(StandardCharsets.UTF_8), null);
        String id = r.get("id").getAsString();
        if (!ID.matcher(id).matches()) {
            throw new IOException("mclo.gs: unexpected id");
        }
        return new Uploaded(id, "https://mclo.gs/" + id, r.has("token") ? r.get("token").getAsString() : null);
    }

    static void delete(String id, String token) throws Exception {
        if (!ID.matcher(id).matches()) {
            throw new IOException("mclo.gs: bad id");
        }
        call("DELETE", API + "/" + id, null, token);
    }

    private static JsonObject call(String method, String url, byte[] body, String token) throws Exception {
        HttpURLConnection con = (HttpURLConnection) new URL(url).openConnection();
        try {
            con.setConnectTimeout(10_000);
            con.setReadTimeout(30_000);
            con.setRequestMethod(method);
            con.setRequestProperty("User-Agent", "minEcraft-twEEk");
            con.setRequestProperty("Accept", "application/json");
            if (token != null) {
                con.setRequestProperty("Authorization", "Bearer " + token);
            }
            if (body != null) {
                con.setDoOutput(true);
                con.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                try (OutputStream out = con.getOutputStream()) {
                    out.write(body);
                }
            }
            int code = con.getResponseCode();
            if (code < 200 || code >= 300) {
                throw new IOException("mclo.gs: HTTP " + code);
            }
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            try (InputStream in = con.getInputStream()) {
                byte[] tmp = new byte[8192];
                int n;
                while ((n = in.read(tmp)) > 0 && buf.size() < 65536) {
                    buf.write(tmp, 0, n);
                }
            }
            JsonObject o = new JsonParser().parse(new String(buf.toByteArray(), StandardCharsets.UTF_8)).getAsJsonObject();
            if (!o.has("success") || !o.get("success").getAsBoolean()) {
                throw new IOException("mclo.gs: not accepted");
            }
            return o;
        } finally {
            con.disconnect();
        }
    }

    // ---------------------------------------------------------------- 読む

    private static String read(Path file) throws IOException {
        long size = Files.size(file);
        if (size <= MAX_BYTES) {
            return decode(Files.readAllBytes(file));
        }
        // 大きすぎるときは、はじめ（MODの一覧など）と終わり（問題が起きた所）だけ
        byte[] head = new byte[HEAD_BYTES], tail = new byte[MAX_BYTES - HEAD_BYTES];
        try (RandomAccessFile in = new RandomAccessFile(file.toFile(), "r")) {
            in.readFully(head);
            in.seek(size - tail.length);
            in.readFully(tail);
        }
        String a = decode(head), b = decode(tail);
        // 途中で切れた行は、消し残しが出ないように捨てる
        a = a.substring(0, a.lastIndexOf('\n') + 1);
        b = b.substring(b.indexOf('\n') + 1);
        return a + "[... omitted ...]\n" + b;
    }

    private static String decode(byte[] data) {
        try {
            return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(data)).toString();
        } catch (CharacterCodingException e) {
            // 端で文字が切れただけなら UTF-8 のまま、そうでなければパソコンの文字コード
            String utf = new String(data, StandardCharsets.UTF_8);
            int bad = 0;
            for (int i = 0; i < utf.length() && bad <= 8; i++) {
                if (utf.charAt(i) == '\uFFFD') {
                    bad++;
                }
            }
            return bad <= 8 ? utf : new String(data, Charset.defaultCharset());
        }
    }

    private static String limitLines(String text) {
        String[] lines = text.split("\n", -1);
        if (lines.length <= MAX_LINES) {
            return text;
        }
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < HEAD_LINES; i++) {
            out.append(lines[i]).append('\n');
        }
        out.append("[... omitted ...]\n");
        for (int i = lines.length - (MAX_LINES - HEAD_LINES); i < lines.length; i++) {
            out.append(lines[i]).append('\n');
        }
        return out.toString();
    }

    // ---------------------------------------------------------------- 個人の情報を消す

    private static final Pattern LOG_LINE = Pattern.compile("^\\[[^\\]\\n]*\\d{2}:\\d{2}:\\d{2}");
    /** 「[...]: <名前> 発言」「[Not Secure] 」「[名前: 結果]」など、サーバー側に出る会話 */
    private static final Pattern SERVER_CHAT = Pattern.compile("\\]: (?:<[^>\\n]{1,60}> |\\* [^\\n]{1,60} |\\[[^\\]\\n]{1,40}\\] )");
    private static final Pattern[] NAME_SOURCES = {
            Pattern.compile("Setting user: ([A-Za-z0-9_]{3,16})"),
            Pattern.compile("UUID of player ([A-Za-z0-9_]{3,16}) is"),
            Pattern.compile("([A-Za-z0-9_]{3,16})\\[/"),
            Pattern.compile("--username[ ,=]+([A-Za-z0-9_]{3,16})"),
            Pattern.compile("\\]: ([A-Za-z0-9_]{3,16}) (?:joined the game|left the game|lost connection)"),
    };
    private static final Map<Pattern, String> RULES = new LinkedHashMap<>();

    static {
        // 鍵・パスワード・ログインの情報
        rule("https?://[^\\s\"']*discord(?:app)?\\.com/api/webhooks/[^\\s\"']+", "<webhook>");
        rule("Session ID is [^)\\s]+", "Session ID is <hidden>");
        rule("(--(?:accessToken|clientId|xuid|uuid|userProperties|username)[ ,=]+)[^\\s,\\]]+", "$1<hidden>");
        rule("(Authorization[\"']?\\s*[:=]\\s*[\"']?)[^\\r\\n\"']+", "$1<hidden>");
        rule("(Bearer )[A-Za-z0-9._~+/=-]{8,}", "$1<hidden>");
        rule("eyJ[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]*", "<hidden>");
        rule("\\b(?:sk-|AIza|gh[pousr]_|github_pat_|tvly-|xox[abp]-)[A-Za-z0-9_-]{16,}", "<hidden>");
        rule("([?&](?:key|token|api_?key|access_token|sig|signature|password|secret|ex|hm|is|X-Amz-[A-Za-z]+)=)[^&\\s\"']+", "$1<hidden>");
        rule("((?:access|auth|refresh|client|bot)?[_-]?(?:token|secret|password|passwd|api[_-]?key)[\"']?\\s*[:=]\\s*[\"']?)[^\\s\"',}&]{6,}", "$1<hidden>");
        // メール・UUID・つないだ先・IP
        rule("[A-Za-z0-9._%+-]+@[A-Za-z0-9-]+(?:\\.[A-Za-z0-9-]+)*\\.[A-Za-z]{2,}", "<email>");
        rule("\\b[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\b", "<uuid>");
        rule("(Connecting to )[^,\\s]+, ?\\d+", "$1<server>");
        rule("(?<![0-9A-Za-z.\\-])(?!127\\.|0\\.0\\.0\\.0)(?:[0-9]{1,3}\\.){3}[0-9]{1,3}(?![0-9.])", "<ip>");
        rule("(?<![\\w:.])(?:[0-9a-f]{1,4}:){4,7}[0-9a-f]{1,4}(?![\\w:])", "<ip>");
        rule("(?<![\\w:.])(?:[0-9a-f]{1,4}:){1,6}(?::[0-9a-f]{1,4}){1,6}(?![\\w:])", "<ip>");
        // パソコンのユーザー名
        rule("([a-z]:(?:\\\\+|/+)Users(?:\\\\+|/+))[^\\\\/\\r\\n:*?\"<>|]+", "$1<user>");
        rule("((?<![\\w.])/(?:home|Users)/)[^/\\s:]+", "$1<user>");
        rule("(USERNAME=)[^\\s,;]+", "$1<user>");
    }

    private static void rule(String regex, String to) {
        RULES.put(Pattern.compile(regex, Pattern.CASE_INSENSITIVE), to);
    }

    /** names は、今いるプレイヤーの名前（本人もふくむ）。home はパソコンのユーザーのフォルダ。 */
    public static String mask(String text, Collection<String> names, String home) {
        text = dropChat(text);
        if (home != null && home.length() > 3) {
            text = text.replace(home, "<home>").replace(home.replace("\\", "\\\\"), "<home>").replace(home.replace('\\', '/'), "<home>");
        }
        Set<String> all = new LinkedHashSet<>();
        for (String n : names) {
            if (n != null && n.length() >= 3) {
                all.add(n);
            }
        }
        for (Pattern p : NAME_SOURCES) {
            Matcher m = p.matcher(text);
            while (m.find() && all.size() < 500) {
                all.add(m.group(1));
            }
        }
        for (Map.Entry<Pattern, String> e : RULES.entrySet()) {
            text = e.getKey().matcher(text).replaceAll(e.getValue());
        }
        return maskNames(text, all);
    }

    /** 同じ人は同じ番号になるように、1回でまとめて置きかえる */
    private static String maskNames(String text, Set<String> names) {
        if (names.isEmpty()) {
            return text;
        }
        Map<String, String> to = new LinkedHashMap<>();
        StringBuilder any = new StringBuilder();
        for (String n : names) {
            to.put(n, "<player" + (to.size() + 1) + ">");
            any.append(any.length() == 0 ? "" : "|").append(Pattern.quote(n));
        }
        Matcher m = Pattern.compile("(?<![A-Za-z0-9_])(?:" + any + ")(?![A-Za-z0-9_])").matcher(text);
        StringBuffer out = new StringBuffer(text.length());
        while (m.find()) {
            m.appendReplacement(out, Matcher.quoteReplacement(to.get(m.group())));
        }
        return m.appendTail(out).toString();
    }

    /** チャットの行は中身を消す（続きの行もふくむ）。 */
    private static String dropChat(String text) {
        StringBuilder out = new StringBuilder(text.length());
        boolean chat = false;
        for (String line : text.split("\n", -1)) {
            boolean start = LOG_LINE.matcher(line).find();
            if (!start && chat) {
                continue;
            }
            chat = false;
            int at = line.indexOf("[CHAT]");
            if (start && at >= 0) {
                chat = true;
                line = line.substring(0, at + 6) + " <hidden>";
            } else if (start && (line.contains("[Not Secure]") || line.contains("issued server command:") || SERVER_CHAT.matcher(line).find())) {
                chat = true;
                line = line.substring(0, line.indexOf("]: ") < 0 ? 0 : line.indexOf("]: ") + 3) + "<chat hidden>";
            }
            out.append(line).append('\n');
        }
        out.setLength(Math.max(0, out.length() - 1));
        return out.toString();
    }
}
