//#file-if TEXTRA
package com.eeeeeeruki.minecrafttweak.textra;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * 翻訳の中身（クライアントでもサーバーでも使う。Minecraft の画面は使わない）。
 * 訳した文は cache.json にためて、同じ文は2回送らない。
 */
public final class TextraJob {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    /** 前の版が「50% chance」の「% c」を書式とまちがえて、おかしく訳した文。 */
    private static final java.util.regex.Pattern OLD_PERCENT = java.util.regex.Pattern.compile("% +[a-zA-Z]");
    private static final String CACHE_VERSION = "#version";
    private static final int BATCH_LINES = 20;
    private static final int BATCH_CHARS = 1500;

    /** 送った行の数と、止まった理由（止まっていなければ null）。 */
    public record Result(int sentLines, String error) {
    }

    private TextraJob() {
    }

    public static Path output(Path root, String namespace) {
        return root.resolve("assets").resolve(namespace).resolve("lang").resolve("ja_jp.json");
    }

    /** 時間がかかるので、背景のスレッドから呼ぶ。publish には、訳せた文が名前空間ごとに渡る。 */
    public static Result run(TextraClient client, Map<String, Map<String, String>> targets, Path root, int limit,
            BooleanSupplier keepGoing, Consumer<Map<String, Map<String, String>>> publish) {
        Map<String, String> cache = new LinkedHashMap<>();
        int sentLines = 0;
        String error = null;
        try {
            Files.createDirectories(root);
            Path cacheFile = root.resolve("cache.json");
            if (Files.isRegularFile(cacheFile)) {
                try {
                    JsonParser.parseString(Files.readString(cacheFile, StandardCharsets.UTF_8)).getAsJsonObject()
                            .entrySet().forEach(e -> cache.put(e.getKey(), e.getValue().getAsString()));
                } catch (RuntimeException e) {
                    MinecraftTweak.LOGGER.warn("minEcraft twEEk: ignoring a broken TexTra cache");
                }
            }
            if (!"2".equals(cache.put(CACHE_VERSION, "2"))) {
                cache.keySet().removeIf(line -> OLD_PERCENT.matcher(line).find()); // 1回だけ訳し直す
            }
            write(root.resolve("pack.mcmeta"),
                    "{\"pack\":{\"pack_format\":34,\"description\":\"Machine translation. Powered by NICT\"}}");

            java.util.Set<String> unique = new java.util.LinkedHashSet<>();
            targets.values().forEach(map -> map.values().forEach(value -> {
                for (String line : value.split("\n", -1)) {
                    if (translatable(line) && !cache.containsKey(line) && unique.size() < limit) {
                        unique.add(line);
                    }
                }
            }));
            List<String> pending = new ArrayList<>(unique);

            // 前の起動の途中でゲームを閉じていても、訳してある分はここで書き出す
            publish.accept(export(root, targets, cache, true));

            try {
                int from = 0;
                while (from < pending.size() && keepGoing.getAsBoolean()) {
                    List<String> lines = new ArrayList<>();
                    List<List<String>> kept = new ArrayList<>();
                    List<String> sent = new ArrayList<>();
                    int chars = 0;
                    while (from < pending.size() && lines.size() < BATCH_LINES
                            && (lines.isEmpty() || chars + pending.get(from).length() <= BATCH_CHARS)) {
                        String line = pending.get(from++);
                        List<String> k = new ArrayList<>();
                        lines.add(line);
                        sent.add(TextraClient.protect(line, k));
                        kept.add(k);
                        chars += line.length();
                    }
                    List<String> result = client.translateLines(sent);
                    if (result == null) {
                        result = new ArrayList<>();
                        for (String one : sent) {
                            Thread.sleep(1000);
                            result.add(client.translate(one).replace("\r", "").replace('\n', ' '));
                        }
                    }
                    for (int i = 0; i < lines.size(); i++) {
                        String done = TextraClient.restore(result.get(i), kept.get(i));
                        // 書式が壊れた訳は使わない（英語のまま。同じ文は送り直さない）
                        cache.put(lines.get(i), done == null ? lines.get(i) : done);
                    }
                    write(cacheFile, GSON.toJson(cache));
                    sentLines += lines.size();
                    // 全部終わる前にゲームを閉じても残るように、まとまりごとに書き出す
                    publish.accept(export(root, targets, cache, false));
                    Thread.sleep(1000); // サーバーに負荷をかけない
                }
            } catch (IOException e) {
                error = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                MinecraftTweak.LOGGER.warn("minEcraft twEEk: TexTra translation stopped: {}", error);
            }

        } catch (IOException e) {
            error = e.getClass().getSimpleName();
            MinecraftTweak.LOGGER.warn("minEcraft twEEk: could not write the translation: {}", e.toString());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return new Result(sentLines, error);
    }

    /** 訳せたところまで ja_jp.json に書き出す（残りは英語）。中身が変わったファイルの文（all のときは全部）を返す。 */
    private static Map<String, Map<String, String>> export(Path root, Map<String, Map<String, String>> targets,
            Map<String, String> cache, boolean all) throws IOException {
        Map<String, Map<String, String>> changed = new LinkedHashMap<>();
        for (Map.Entry<String, Map<String, String>> target : targets.entrySet()) {
            Map<String, String> japanese = new LinkedHashMap<>();
            target.getValue().forEach((key, value) -> {
                String[] lines = value.split("\n", -1);
                boolean any = false;
                for (int i = 0; i < lines.length; i++) {
                    String ja = cache.get(lines[i]);
                    if (ja != null && !ja.equals(lines[i])) {
                        lines[i] = ja;
                        any = true;
                    }
                }
                if (any) {
                    japanese.put(key, String.join("\n", lines));
                }
            });
            if (!japanese.isEmpty()) {
                Path file = output(root, target.getKey());
                String json = GSON.toJson(japanese);
                if (!Files.isRegularFile(file) || !Files.readString(file, StandardCharsets.UTF_8).equals(json)) {
                    Files.createDirectories(file.getParent());
                    write(file, json);
                    changed.put(target.getKey(), japanese);
                } else if (all) {
                    changed.put(target.getKey(), japanese);
                }
            }
        }
        return changed;
    }

    private static boolean translatable(String line) {
        return line.length() <= BATCH_CHARS && line.chars().anyMatch(c -> c < 128 && Character.isLetter(c));
    }

    private static void write(Path file, String text) throws IOException {
        Path temp = file.resolveSibling(file.getFileName() + ".tmp");
        Files.writeString(temp, text, StandardCharsets.UTF_8);
        Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
    }
}
