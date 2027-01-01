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

/** クイックチャットに登録した文（config/minecrafttweak/quick_chat.txt に1行ずつ。「#」で始まる行は説明）。 */
public final class QuickChatList {
    public static final int MAX_LENGTH = 256;
    public static final int MAX_ENTRIES = 200;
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

    /** 読み込む。ファイルがなければ、最初の例を入れて作る。読めなければ null。 */
    public static List<String> load() {
        Path file = file();
        try {
            if (!Files.exists(file)) {
                List<String> first = new ArrayList<>();
                for (int i = 1; i <= DEFAULTS; i++) {
                    first.add(text("minecrafttweak.quick_chat.default." + i));
                }
                save(first);
                return first;
            }
            return parse(Files.readAllLines(file, StandardCharsets.UTF_8));
        } catch (Exception e) {
            MinecraftTweak.LOGGER.warn("minEcraft twEEk: could not read the quick chat list", e);
            return null;
        }
    }

    public static List<String> parse(List<String> lines) {
        List<String> list = new ArrayList<>();
        for (String line : lines) {
            String s = clean(line);
            // コマンドは送らない（ふつうのチャットとして流れてしまうため）
            if (!s.isEmpty() && !s.startsWith("#") && !s.startsWith("/") && list.size() < MAX_ENTRIES) {
                list.add(s);
            }
        }
        return list;
    }

    /** 1行にして、前後の空白を取り、長すぎる分を切る。 */
    public static String clean(String text) {
        String s = text == null ? "" : text.replace("\uFEFF", "").replaceAll("\\s+", " ").trim();
        return s.length() > MAX_LENGTH ? s.substring(0, MAX_LENGTH).trim() : s;
    }

    /** 登録できない文なら、その理由の言語キー。できるなら null。 */
    public static String problem(String cleaned) {
        if (cleaned.isEmpty()) {
            return "minecrafttweak.quick_chat.empty";
        }
        return cleaned.startsWith("/") || cleaned.startsWith("#") ? "minecrafttweak.quick_chat.bad_start" : null;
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
