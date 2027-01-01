package com.eeeeeeruki.minecrafttweak.paper;

// mod 版の server/ChatFileFormat.java のコピー（直すときは両方直す）

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Locale;

/**
 * チャットのファイル添付で使うデータの形と、ファイル名の安全な直し方。
 * Minecraft のクラスを使わない（クライアントとサーバーの両方から使う）。
 *
 * 大きいファイル（数GB）も送れるように、中身は少しずつ送って、そのままディスクに書く（まとめてメモリに置かない）。
 * - 送り始め: [本文の長さ2バイト][本文][名前の長さ2バイト][名前][大きさ8バイト]。続けて中身を {@link #UP_CHUNK} バイトずつ
 * - サーバーは、書けた分の番号を返事する。返事より {@link #UP_WINDOW} 個より先は送らない
 * - 受け取り: まず名前と大きさを聞いて、確認してから、{@link #DOWN_WINDOW} 個ずつ「ください」と言う
 */
public final class ChatFileFormat {
    /** 画像と同じ通信路で送るときの見出しの頭。 */
    public static final String CAPTION = "@file";
    /** 送り始め・中身・中止の見出し。 */
    public static final String BEGIN = "@file2";
    public static final String CHUNK = "@file2:d";
    public static final String CANCEL = "@file2:x";
    /** 「このファイルをください」の頭（後ろはファイルの番号と、何個目からか）。返事の番号も同じ頭。 */
    public static final String REQUEST_PREFIX = "@file:";
    /** サーバーが「ここまで書けた」と返事するときの番号。 */
    public static final String ACK_ID = "@file:ack";
    /** チャットの「[ファイル]」を押したときの目印（後ろはファイルの番号）。 */
    public static final String TAG_PREFIX = "minecrafttweak:file:";
    /** 「フォルダを開く」の目印。 */
    public static final String OPEN_FOLDER = "minecrafttweak:openfiles";
    /** 「中止」の目印。 */
    public static final String CANCEL_TAG = "minecrafttweak:cancelfile";
    /** 送れる大きさの、設定できる最大（KB）。4GB。 */
    public static final int MAX_KB = 4 * 1024 * 1024;
    /** 送るときの1個の大きさ（サーバーへの1回の通信は 32KB まで）。 */
    public static final int UP_CHUNK = 30000;
    /** 返事を待たずに送る数と、サーバーが何個ごとに返事するか。 */
    public static final int UP_WINDOW = 16;
    public static final int UP_ACK_EVERY = 4;
    /** 1ティック（0.05秒）に送る数。多すぎると、サーバー（Paper など）に切断される。 */
    public static final int UP_PER_TICK = 10;
    /** 受け取るときの1個の大きさと、一度に頼む数。 */
    public static final int DOWN_CHUNK = 256 * 1024;
    public static final int DOWN_WINDOW = 4;
    private static final int MAX_NAME = 80;

    private ChatFileFormat() {
    }

    /** 名前と大きさ（送り始めは本文も）。 */
    public static final class Header {
        public final String text;
        public final String name;
        public final long size;

        Header(String text, String name, long size) {
            this.text = text;
            this.name = name;
            this.size = size;
        }
    }

    public static int chunks(long size, int chunk) {
        return (int) Math.max(1, (size + chunk - 1) / chunk);
    }

    /** 送り始めの形にする。 */
    public static byte[] packHeader(String text, String name, long size) {
        return prefix(text, packInfo(name, size));
    }

    /** 名前と大きさの形にする。 */
    public static byte[] packInfo(String name, long size) {
        byte[] length = new byte[8];
        for (int i = 0; i < 8; i++) {
            length[i] = (byte) (size >>> (56 - 8 * i));
        }
        return prefix(name, length);
    }

    private static byte[] prefix(String head, byte[] rest) {
        byte[] h = head.getBytes(StandardCharsets.UTF_8);
        int len = Math.min(h.length, 0xFFFF);
        byte[] out = new byte[2 + len + rest.length];
        out[0] = (byte) (len >> 8);
        out[1] = (byte) len;
        System.arraycopy(h, 0, out, 2, len);
        System.arraycopy(rest, 0, out, 2 + len, rest.length);
        return out;
    }

    private static int headLength(byte[] data, int from) {
        if (data == null || data.length < from + 2) {
            return -1;
        }
        int len = ((data[from] & 0xFF) << 8) | (data[from + 1] & 0xFF);
        return data.length < from + 2 + len ? -1 : len;
    }

    /** サーバーが送り始めを読む。こわれていたら null。名前は安全な形に直す。 */
    public static Header readHeader(byte[] data) {
        int textLen = headLength(data, 0);
        if (textLen < 0) {
            return null;
        }
        Header info = readInfo(Arrays.copyOfRange(data, 2 + textLen, data.length));
        return info == null ? null : new Header(new String(data, 2, textLen, StandardCharsets.UTF_8), info.name, info.size);
    }

    /** 名前と大きさを読む。こわれていたら null。名前は安全な形に直す。 */
    public static Header readInfo(byte[] data) {
        int nameLen = headLength(data, 0);
        if (nameLen < 0 || data.length != 2 + nameLen + 8) {
            return null;
        }
        long size = 0;
        for (int i = 2 + nameLen; i < data.length; i++) {
            size = size << 8 | (data[i] & 0xFF);
        }
        return size <= 0 || size > MAX_KB * 1024L ? null
                : new Header("", safeName(new String(data, 2, nameLen, StandardCharsets.UTF_8)), size);
    }

    /** ファイルの番号（推測できないように、でたらめな20文字）。 */
    public static String newId() {
        byte[] h = new byte[10];
        new java.security.SecureRandom().nextBytes(h);
        StringBuilder b = new StringBuilder(20);
        for (byte x : h) {
            b.append(Character.forDigit((x >> 4) & 0xF, 16)).append(Character.forDigit(x & 0xF, 16));
        }
        return b.toString();
    }

    /** 同じ名前があれば番号を付けて、部分ファイルを本当の名前にする（上書きしない）。 */
    public static java.io.File moveUnique(java.io.File part, java.io.File dir, String name) throws java.io.IOException {
        int dot = name.lastIndexOf('.');
        String stem = dot > 0 ? name.substring(0, dot) : name;
        String ext = dot > 0 ? name.substring(dot) : "";
        for (int i = 1; i <= 1000; i++) {
            java.io.File target = new java.io.File(dir, i == 1 ? name : stem + " (" + i + ")" + ext);
            try {
                java.nio.file.Files.move(part.toPath(), target.toPath());
                return target;
            } catch (java.nio.file.FileAlreadyExistsException ignored) {
            }
        }
        throw new java.io.IOException("too many files with the same name");
    }

    /**
     * 受け取った名前を、保存しても安全な名前にする。フォルダの指定、見えない文字（文字の向きを逆にする記号など）、
     * Windows で使えない文字と名前、末尾の点と空白を取り除く。長い名前は、拡張子を残して短くする。
     */
    public static String safeName(String raw) {
        String n = raw == null ? "" : raw;
        n = n.substring(Math.max(n.lastIndexOf('/'), n.lastIndexOf('\\')) + 1);
        StringBuilder b = new StringBuilder();
        boolean space = false;
        for (int i = 0; i < n.length(); ) {
            int c = n.codePointAt(i);
            i += Character.charCount(c);
            int type = Character.getType(c);
            if (type == Character.CONTROL || type == Character.FORMAT || type == Character.UNASSIGNED
                    || type == Character.PRIVATE_USE || type == Character.SURROGATE || type == Character.LINE_SEPARATOR
                    || type == Character.PARAGRAPH_SEPARATOR || c == '§' || c == 0x115F || c == 0x1160 || c == 0x3164 || c == 0xFFA0) {
                continue; // 最後の4つは、空白に見える文字
            }
            if (Character.isSpaceChar(c) || c == 0x2800) {
                // 空白を並べて本当の拡張子を隠せないように、続く空白は1つにする
                if (!space) {
                    b.append(' ');
                }
                space = true;
                continue;
            }
            space = false;
            b.appendCodePoint("<>:\"|?*".indexOf(c) >= 0 ? '_' : c);
        }
        String s = trimDots(b.toString());
        if (s.codePointCount(0, s.length()) > MAX_NAME) {
            int dot = s.lastIndexOf('.');
            String ext = dot > 0 && s.length() - dot <= 16 ? s.substring(dot) : "";
            int keep = MAX_NAME - ext.length();
            s = trimDots(s.substring(0, s.offsetByCodePoints(0, keep)) + ext);
        }
        if (s.isEmpty()) {
            return "file";
        }
        int first = s.indexOf('.');
        String base = (first < 0 ? s : s.substring(0, first)).trim().toUpperCase(Locale.ROOT);
        if (base.matches("CON|PRN|AUX|NUL|CONIN\\$|CONOUT\\$|(COM|LPT)[0-9¹²³]")) {
            s = "_" + s; // Windows で特別な意味を持つ名前
        }
        return s;
    }

    private static String trimDots(String s) {
        int from = 0;
        int to = s.length();
        while (from < to && (s.charAt(from) == '.' || s.charAt(from) == ' ')) {
            from++;
        }
        while (to > from && (s.charAt(to - 1) == '.' || s.charAt(to - 1) == ' ')) {
            to--;
        }
        return s.substring(from, to);
    }

    /** 開くとプログラムが動くことがある種類か。 */
    public static boolean risky(String name) {
        int dot = name.lastIndexOf('.');
        if (dot < 0) {
            return false;
        }
        return name.substring(dot + 1).toLowerCase(Locale.ROOT).matches(
                "exe|bat|cmd|com|scr|pif|cpl|msi|msp|msix|appx|ps1|ps1xml|psm1|vbs|vbe|vb|js|jse|wsf|wsh|hta|jar|jnlp|lnk|url|scf"
                        + "|reg|inf|dll|sys|chm|iso|img|vhd|vhdx|sh|command|app|apk|deb|rpm|appimage|py|pyw|docm|xlsm|pptm");
    }

    /** 表示用の大きさ。 */
    public static String size(long bytes) {
        if (bytes < 1024 * 1024) {
            return Math.max(1, (bytes + 1023) / 1024) + "KB";
        }
        return bytes < 1024L * 1024 * 1024 ? String.format(Locale.ROOT, "%.1fMB", bytes / 1048576.0)
                : String.format(Locale.ROOT, "%.2fGB", bytes / 1073741824.0);
    }

    public static int percent(long done, long total) {
        return total <= 0 ? 0 : (int) Math.min(100, done * 100 / total);
    }

    public static final String DEFAULT_FOLDER = "minecrafttweak-downloads";

    /**
     * 受け取ったファイルの保存先。設定が空なら、ゲームのフォルダの中の {@link #DEFAULT_FOLDER}。
     * 置いただけで次の起動のときに動いてしまう場所（mods やスタートアップ）と、おかしな場所なら null。
     */
    public static java.io.File downloadFolder(java.io.File gameDir, String setting) {
        String text = setting == null ? "" : setting.trim();
        if (text.length() > 1 && text.startsWith("\"") && text.endsWith("\"")) {
            text = text.substring(1, text.length() - 1).trim(); // 「パスのコピー」で付く引用符
        }
        if (text.isEmpty()) {
            return new java.io.File(gameDir, DEFAULT_FOLDER);
        }
        try {
            java.nio.file.Path game = gameDir.toPath().toAbsolutePath().normalize();
            java.nio.file.Path path = java.nio.file.Paths.get(text);
            if (!path.isAbsolute()) {
                path = game.resolve(path);
            }
            path = path.toAbsolutePath().normalize();
            String target = slashed(path);
            String base = slashed(game);
            if (target.startsWith(base + "mods/") || target.startsWith(base + "coremods/")
                    || target.contains("/start menu/programs/startup/") || target.contains("/.config/autostart/")) {
                return null;
            }
            return path.toFile();
        } catch (Exception e) {
            return null;
        }
    }

    private static String slashed(java.nio.file.Path path) {
        String s = path.toString().replace('\\', '/').toLowerCase(java.util.Locale.ROOT);
        return s.endsWith("/") ? s : s + "/";
    }
}
