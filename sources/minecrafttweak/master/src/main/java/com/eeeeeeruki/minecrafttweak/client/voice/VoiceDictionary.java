//#file-if VOICE
package com.eeeeeeruki.minecrafttweak.client.voice;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 読み上げの辞書（config/minecrafttweak/voice_dictionary.txt。「読み替え前=読み替え後」を1行ずつ）。
 * 読み替え前を「/正規表現/」と書くと正規表現として使う（ずんだもんβの辞書と同じ書き方）。
 * ずんだもんβ（/showdict の JSON）と KuronekoServer（version 1 の JSON）から読み込める。
 */
public final class VoiceDictionary {
    private VoiceDictionary() {
    }

    /** 読み替えの1つ。pattern は正規表現のときだけ。 */
    public record Rule(String from, String to, Pattern pattern) {
        String apply(String s) {
            if (pattern != null) {
                return pattern.matcher(s).replaceAll(java.util.regex.Matcher.quoteReplacement(to));
            }
            return s.replace(from, to);
        }
    }

    private static final int MAX_LENGTH = 200;
    private static final Map<String, String> ENTRIES = new LinkedHashMap<>();
    private static List<Rule> rules = new ArrayList<>();
    private static long loadedTime = -1;

    public static Path file() {
        return Minecraft.getInstance().gameDirectory.toPath().resolve("config").resolve(MinecraftTweak.MODID)
                .resolve("voice_dictionary.txt");
    }

    /** ファイルが変わっていたら読みなおす。 */
    private static synchronized void load() {
        Path file = file();
        try {
            if (!Files.exists(file)) {
                Files.createDirectories(file.getParent());
                Files.writeString(file, I18n.get("minecrafttweak.voice.dictionary_header").replace("\\n", "\n") + "\n",
                        StandardCharsets.UTF_8);
            }
            long time = Files.getLastModifiedTime(file).toMillis();
            if (time == loadedTime) {
                return;
            }
            loadedTime = time;
            ENTRIES.clear();
            for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                if (line.isBlank() || line.startsWith("#")) {
                    continue;
                }
                int eq = isRegex(line) ? line.indexOf("/=", 1) + 1 : line.indexOf('=');
                if (eq > 0) {
                    ENTRIES.put(line.substring(0, eq), line.substring(eq + 1));
                }
            }
            rebuild();
        } catch (Exception e) {
            MinecraftTweak.LOGGER.debug("minEcraft twEEk: could not read the voice dictionary", e);
        }
    }

    private static boolean isRegex(String word) {
        return word.length() >= 3 && word.startsWith("/") && word.indexOf('/', 1) > 1;
    }

    private static void rebuild() {
        List<Rule> list = new ArrayList<>();
        for (Map.Entry<String, String> e : ENTRIES.entrySet()) {
            String from = e.getKey();
            Pattern pattern = null;
            if (from.length() >= 3 && from.startsWith("/") && from.endsWith("/")) {
                try {
                    pattern = Pattern.compile(from.substring(1, from.length() - 1));
                } catch (RuntimeException ex) {
                    continue; // 正しくない正規表現は使わない
                }
            }
            list.add(new Rule(from, e.getValue(), pattern));
        }
        // 長い語から先に読み替える（正規表現は最後）
        list.sort((a, b) -> {
            if ((a.pattern() == null) != (b.pattern() == null)) {
                return a.pattern() == null ? -1 : 1;
            }
            return Integer.compare(b.from().length(), a.from().length());
        });
        rules = list;
    }

    public static synchronized List<Rule> rules() {
        load();
        return rules;
    }

    /** 画面に出す一覧（登録した順）。 */
    public static synchronized List<Map.Entry<String, String>> entries() {
        load();
        return new ArrayList<>(ENTRIES.entrySet());
    }

    /** 登録する（同じ語があれば読みを置きかえる）。だめなら理由の言語キー。 */
    public static synchronized String put(String word, String reading) {
        load();
        word = clean(word);
        reading = clean(reading);
        if (word.isEmpty()) {
            return "minecrafttweak.voice.dict.empty";
        }
        if (word.length() > MAX_LENGTH || reading.length() > MAX_LENGTH) {
            return "minecrafttweak.voice.dict.too_long";
        }
        if (word.startsWith("/") && word.endsWith("/") && word.length() >= 3) {
            try {
                Pattern.compile(word.substring(1, word.length() - 1));
            } catch (RuntimeException e) {
                return "minecrafttweak.voice.dict.bad_regex";
            }
        }
        ENTRIES.put(word, reading);
        return save() ? null : "minecrafttweak.voice.dict.save_failed";
    }

    public static synchronized void remove(String word) {
        load();
        if (ENTRIES.remove(word) != null) {
            save();
        }
    }

    private static String clean(String s) {
        return s == null ? "" : s.replace("\r", "").replace("\n", " ").trim();
    }

    private static boolean save() {
        StringBuilder sb = new StringBuilder(I18n.get("minecrafttweak.voice.dictionary_header").replace("\\n", "\n")).append('\n');
        for (Map.Entry<String, String> e : ENTRIES.entrySet()) {
            sb.append(e.getKey()).append('=').append(e.getValue()).append('\n');
        }
        try {
            Path file = file();
            Files.createDirectories(file.getParent());
            Files.writeString(file, sb.toString(), StandardCharsets.UTF_8);
            loadedTime = Files.getLastModifiedTime(file).toMillis();
            rebuild();
            return true;
        } catch (Exception e) {
            MinecraftTweak.LOGGER.warn("minEcraft twEEk: could not save the voice dictionary", e);
            return false;
        }
    }

    /** 読み込んだ結果。format は言語キー（失敗なら error に言語キー）。 */
    public record ImportResult(int count, String format, String error) {
    }

    /**
     * JSON を読み込んで足す（同じ語は置きかえる）。
     * ・KuronekoServer: {"version": 1, "data": [{"before": "...", "after": "..."}]}
     * ・ずんだもんβ: {"語": "読み", ...}
     */
    public static synchronized ImportResult importJson(Path path) {
        load();
        JsonElement root;
        try {
            if (Files.size(path) > 4L * 1024 * 1024) {
                return new ImportResult(0, null, "minecrafttweak.voice.dict.import_too_big");
            }
            String text = Files.readString(path, StandardCharsets.UTF_8);
            if (text.startsWith("\uFEFF")) {
                text = text.substring(1);
            }
            root = JsonParser.parseString(text);
        } catch (Exception e) {
            return new ImportResult(0, null, "minecrafttweak.voice.dict.import_bad");
        }
        if (!root.isJsonObject()) {
            return new ImportResult(0, null, "minecrafttweak.voice.dict.import_unknown");
        }
        JsonObject obj = root.getAsJsonObject();
        Map<String, String> found = new LinkedHashMap<>();
        String format;
        if (obj.has("data") && obj.get("data").isJsonArray()) {
            format = "minecrafttweak.voice.dict.format_kuroneko";
            for (JsonElement el : obj.getAsJsonArray("data")) {
                if (!el.isJsonObject()) {
                    continue;
                }
                JsonObject o = el.getAsJsonObject();
                String from = string(o, "before", "word");
                String to = string(o, "after", "reading");
                if (from != null && to != null) {
                    found.put(from, to);
                }
            }
        } else {
            format = "minecrafttweak.voice.dict.format_zunda";
            for (Map.Entry<String, JsonElement> e : obj.entrySet()) {
                if (e.getValue().isJsonPrimitive()) {
                    found.put(e.getKey(), e.getValue().getAsString());
                }
            }
        }
        int count = 0;
        for (Map.Entry<String, String> e : found.entrySet()) {
            String word = clean(e.getKey());
            String reading = clean(e.getValue());
            if (word.isEmpty() || word.length() > MAX_LENGTH || reading.length() > MAX_LENGTH) {
                continue;
            }
            ENTRIES.put(word, reading);
            count++;
        }
        if (count == 0) {
            return new ImportResult(0, null, "minecrafttweak.voice.dict.import_empty");
        }
        if (!save()) {
            return new ImportResult(0, null, "minecrafttweak.voice.dict.save_failed");
        }
        return new ImportResult(count, format, null);
    }

    private static String string(JsonObject o, String a, String b) {
        JsonElement e = o.has(a) ? o.get(a) : o.get(b);
        return e != null && e.isJsonPrimitive() ? e.getAsString() : null;
    }
}
