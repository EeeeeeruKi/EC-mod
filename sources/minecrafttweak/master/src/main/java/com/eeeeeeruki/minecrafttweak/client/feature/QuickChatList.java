package com.eeeeeeruki.minecrafttweak.client.feature;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;
import net.minecraft.client.Minecraft;
//#if LEGACY
import net.minecraft.client.resources.I18n;
//#else
import net.minecraft.client.resources.language.I18n;
//#endif

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * クイックチャットに登録した文（config/minecrafttweak/quick_chat.txt に1行ずつ。「#」で始まる行は説明）。
 * 表示名を付けた行は「表示名（タブ）文」。読み込んだあとも、この形のまま持つ。
 */
public final class QuickChatList {
    public static final int MAX_LENGTH = 256;
    public static final int MAX_ENTRIES = 200;
    public static final int MAX_LABEL = 32;
    private static final int DEFAULTS = 5;

    private QuickChatList() {
    }

    private static Path file() {
//#if LEGACY
        Path game = Minecraft.getMinecraft().gameDir.toPath();
//#else
        Path game = Minecraft.getInstance().gameDirectory.toPath();
//#endif
        return game.resolve("config").resolve("minecrafttweak").resolve("quick_chat.txt");
    }

    private static String text(String key) {
//#if LEGACY
        return I18n.format(key);
//#else
        return I18n.get(key);
//#endif
    }

    /** 最初の例。長いものは、改行した表示名を付ける（文に改行を入れると、2回に分けて送られるため）。 */
    private static String defaultEntry(int i) {
        return entry(text("minecrafttweak.quick_chat.default." + i + ".name"), text("minecrafttweak.quick_chat.default." + i));
    }

    /** 読み込む。ファイルがなければ、最初の例を入れて作る。読めなければ null。 */
    public static List<String> load() {
        Path file = file();
        try {
            if (!Files.exists(file)) {
                List<String> first = new ArrayList<>();
                for (int i = 1; i <= DEFAULTS; i++) {
                    first.add(defaultEntry(i));
                }
                save(first);
                return first;
            }
            List<String> list = parse(Files.readAllLines(file, StandardCharsets.UTF_8));
            // 前の版で作った最初の例（表示名なしのまま）にも、改行を入れた表示名を付ける
            for (int i = 1; i <= DEFAULTS; i++) {
                int at = list.indexOf(text("minecrafttweak.quick_chat.default." + i));
                if (at >= 0) {
                    list.set(at, defaultEntry(i));
                }
            }
            return list;
        } catch (Exception e) {
            MinecraftTweak.LOGGER.warn("minEcraft twEEk: could not read the quick chat list", e);
            return null;
        }
    }

    public static List<String> parse(List<String> lines) {
        List<String> list = new ArrayList<>();
        for (String line : lines) {
            int tab = line.indexOf('\t');
            String s = clean(tab < 0 ? line : line.substring(tab + 1));
            // コマンドは送らない（ふつうのチャットとして流れてしまうため）
            if (!s.isEmpty() && !s.startsWith("#") && !s.startsWith("/") && list.size() < MAX_ENTRIES) {
                list.add(entry(tab < 0 ? "" : line.substring(0, tab), s));
            }
        }
        return list;
    }

    /** 表示名（空でもいい）と文から、1行分を作る。文は clean してから渡す。 */
    public static String entry(String label, String message) {
        String name = clean(label);
        if (name.length() > MAX_LABEL) {
            name = name.substring(0, MAX_LABEL).trim();
        }
        return name.isEmpty() || name.startsWith("#") ? message : name + "\t" + message;
    }

    /** ホイールに出す名前（表示名がなければ文そのもの）。 */
    public static String label(String entry) {
        int tab = entry.indexOf('\t');
        return tab < 0 ? entry : entry.substring(0, tab);
    }

    /** チャットに送る文。 */
    public static String message(String entry) {
        return entry.substring(entry.indexOf('\t') + 1);
    }

    /** 1行にして、前後の空白を取り、長すぎる分を切る。 */
    public static String clean(String text) {
        String s = text == null ? "" : text.replace("\uFEFF", "").replaceAll("\\s+", " ").trim();
        return s.length() > MAX_LENGTH ? s.substring(0, MAX_LENGTH).trim() : s;
    }

    /** 入力した「\\n」（円記号と n）のところで行に分ける。空の行は捨てる。 */
    public static List<String> lines(String text) {
        List<String> out = new ArrayList<>();
        for (String part : text.split("\\\\n")) {
            String s = part.trim();
            if (!s.isEmpty()) {
                out.add(s);
            }
        }
        return out;
    }

    /** 登録できない文なら、その理由の言語キー。できるなら null。 */
    public static String problem(String cleaned) {
        List<String> lines = lines(cleaned);
        if (lines.isEmpty()) {
            return "minecrafttweak.quick_chat.empty";
        }
        for (String line : lines) {
            if (line.startsWith("/")) {
                return "minecrafttweak.quick_chat.bad_start";
            }
        }
        return cleaned.startsWith("#") ? "minecrafttweak.quick_chat.bad_start" : null;
    }

    public static boolean save(List<String> list) {
        StringBuilder sb = new StringBuilder("# ").append(text("minecrafttweak.quick_chat.file_header")).append('\n');
        for (String s : list) {
            sb.append(s).append('\n');
        }
        try {
            Path file = file();
            Files.createDirectories(file.getParent());
            Files.write(file, sb.toString().getBytes(StandardCharsets.UTF_8));
            return true;
        } catch (Exception e) {
            MinecraftTweak.LOGGER.warn("minEcraft twEEk: could not save the quick chat list", e);
            return false;
        }
    }
}
