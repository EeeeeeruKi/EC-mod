//#file-if VOICE
package com.eeeeeeruki.minecrafttweak.client.voice;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;
import com.eeeeeeruki.minecrafttweak.feature.client.VoiceReadingFeature;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * 読み上げの声をプレイヤーごとに決めるコマンド（自分の画面だけ）。
 * /voicevox voice <名前> <キャラクター> <スタイル>  … 例: /voicevox voice Steve ずんだもん あまあま
 * /voicevox voice <名前> reset                      … 自動で決まる声に戻す
 * /voicevox list                                    … 使えるキャラクターとスタイルを表示する
 * キャラクターとスタイルの一覧は、つながっているソフト（VOICEVOX など）の /speakers から読む。
 * 決めた声は名前ごとに config/minecrafttweak/voice_players.json に残す（Call AI の名前も使える）。
 */
public final class VoiceCommand {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    /** キャラクター名 → (スタイル名 → 番号) */
    private static volatile Map<String, Map<String, Integer>> speakers = Map.of();
    private static volatile String speakersFrom = "";
    private static volatile long speakersTime;

    private static Map<String, Integer> overrides;

    private VoiceCommand() {
    }

    public static void init() {
        NeoForge.EVENT_BUS.addListener((RegisterClientCommandsEvent e) -> register(e.getDispatcher()));
    }

    private static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("voicevox")
                .then(Commands.literal("list").executes(ctx -> list()))
                .then(Commands.literal("dict").executes(ctx -> dict()))
                .then(Commands.literal("core").executes(ctx -> core()))
                .then(Commands.literal("volume").executes(ctx -> volume(-1))
                        .then(Commands.argument("percent", com.mojang.brigadier.arguments.IntegerArgumentType.integer(0, 200))
                                .executes(ctx -> volume(com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "percent")))))
                .then(Commands.literal("voice")
                        .then(Commands.argument("player", StringArgumentType.word())
                                .suggests(VoiceCommand::suggestPlayers)
                                .then(Commands.literal("reset").executes(ctx -> reset(StringArgumentType.getString(ctx, "player"))))
                                .then(Commands.argument("voice", StringArgumentType.greedyString())
                                        .suggests(VoiceCommand::suggestVoices)
                                        .executes(VoiceCommand::set)))));
    }

    // ---------------------------------------------------------------- 候補

    private static CompletableFuture<Suggestions> suggestPlayers(CommandContext<CommandSourceStack> ctx, SuggestionsBuilder b) {
        Minecraft mc = Minecraft.getInstance();
        String typed = b.getRemaining().toLowerCase(Locale.ROOT);
        List<String> names = new ArrayList<>();
        if (mc.getConnection() != null) {
            for (PlayerInfo info : mc.getConnection().getOnlinePlayers()) {
                names.add(info.getProfile().getName());
            }
        }
        names.addAll(overrides().keySet());
        for (String name : names) {
            if (name.toLowerCase(Locale.ROOT).startsWith(typed)) {
                b.suggest(name);
            }
        }
        return b.buildFuture();
    }

    private static CompletableFuture<Suggestions> suggestVoices(CommandContext<CommandSourceStack> ctx, SuggestionsBuilder b) {
        String typed = b.getRemaining();
        return speakersAsync().thenApply(all -> {
            for (Map.Entry<String, Map<String, Integer>> sp : all.entrySet()) {
                for (String style : sp.getValue().keySet()) {
                    String text = sp.getKey() + " " + style;
                    if (text.startsWith(typed)) {
                        b.suggest(text);
                    }
                }
            }
            if ("reset".startsWith(typed)) {
                b.suggest("reset");
            }
            return b.build();
        });
    }

    // ---------------------------------------------------------------- 実行

    /** 読み上げの音量（自分のPCだけ）。percent が負なら、いまの音量を表示する。 */
    private static int volume(int percent) {
        com.eeeeeeruki.minecrafttweak.feature.client.VoiceReadingFeature f =
                com.eeeeeeruki.minecrafttweak.feature.client.VoiceReadingFeature.INSTANCE;
        if (percent < 0) {
            say(Component.translatable("minecrafttweak.voice.cmd.volume_now", f.volume.get()));
            return 1;
        }
        for (com.eeeeeeruki.minecrafttweak.core.FeatureOption option : f.options()) {
            if (option.id().equals("volume")) {
                Component error = option.apply(Integer.toString(percent));
                say(error != null ? error : Component.translatable("minecrafttweak.voice.cmd.volume", percent));
            }
        }
        return 1;
    }

    private static int set(CommandContext<CommandSourceStack> ctx) {
        String player = StringArgumentType.getString(ctx, "player");
        String voice = StringArgumentType.getString(ctx, "voice").trim();
        if (voice.equalsIgnoreCase("reset")) {
            return reset(player);
        }
        speakersAsync().whenComplete((all, err) -> Minecraft.getInstance().execute(() -> {
            if (err != null || all.isEmpty()) {
                say(Component.translatable("minecrafttweak.voice.cmd.no_engine", where()).withStyle(ChatFormatting.RED));
                return;
            }
            Integer id = find(all, voice);
            if (id == null) {
                say(Component.translatable("minecrafttweak.voice.cmd.not_found", voice).withStyle(ChatFormatting.RED));
                return;
            }
            overrides().put(player.toLowerCase(Locale.ROOT), id);
            save();
            say(Component.translatable("minecrafttweak.voice.cmd.set", player, voice, id).withStyle(ChatFormatting.YELLOW));
            // ほかの人が声を作っている間は、チャットの声はその人の割り当てになる
            if (!VoiceReader.localOnly() && (VoiceRelay.role() == 2 || VoiceRelay.role() == 4)) {
                say(Component.translatable("minecrafttweak.voice.cmd.relayed").withStyle(ChatFormatting.GRAY));
            }
            if (!VoiceReadingFeature.on()) {
                say(Component.translatable("minecrafttweak.voice.cmd.off").withStyle(ChatFormatting.GRAY));
            }
        }));
        return 1;
    }

    private static int reset(String player) {
        overrides().remove(player.toLowerCase(Locale.ROOT));
        save();
        say(Component.translatable("minecrafttweak.voice.cmd.reset", player).withStyle(ChatFormatting.YELLOW));
        return 1;
    }

    /** /voicevox dict: 辞書の画面を開く（チャットが閉じたあとに開く）。 */
    private static int dict() {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        mc.tell(() -> mc.setScreen(new VoiceDictScreen(null)));
        return 1;
    }

    /** /voicevox core: VOICEVOX CORE を入れる画面を開く。 */
    private static int core() {
        Minecraft mc = Minecraft.getInstance();
        mc.tell(() -> mc.setScreen(new VoxCoreScreen(null)));
        return 1;
    }

    private static int list() {
        speakersAsync().whenComplete((all, err) -> Minecraft.getInstance().execute(() -> {
            if (err != null || all.isEmpty()) {
                say(Component.translatable("minecrafttweak.voice.cmd.no_engine", where()).withStyle(ChatFormatting.RED));
                return;
            }
            say(Component.translatable("minecrafttweak.voice.cmd.list").withStyle(ChatFormatting.YELLOW));
            for (Map.Entry<String, Map<String, Integer>> sp : all.entrySet()) {
                say(Component.literal(" " + sp.getKey() + ": " + String.join(" / ", sp.getValue().keySet()))
                        .withStyle(ChatFormatting.GRAY));
            }
        }));
        return 1;
    }

    /** 「キャラクター スタイル」から番号を探す（スタイルを省くと最初のスタイル）。 */
    private static Integer find(Map<String, Map<String, Integer>> all, String voice) {
        for (Map.Entry<String, Map<String, Integer>> sp : all.entrySet()) {
            String name = sp.getKey();
            if (voice.equals(name)) {
                return sp.getValue().values().stream().findFirst().orElse(null);
            }
            if (voice.startsWith(name + " ")) {
                String style = voice.substring(name.length() + 1).trim();
                Integer id = sp.getValue().get(style);
                if (id != null) {
                    return id;
                }
            }
        }
        return null;
    }

    private static void say(Component text) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.gui != null) {
            mc.gui.getChat().addMessage(text);
        }
    }

    // ---------------------------------------------------------------- 読み上げ側から使う

    /** その名前の人に決めた声（決めていなければ null）。 */
    public static Integer voiceFor(String name) {
        if (name == null) {
            return null;
        }
        Integer id = overrides().get(name.toLowerCase(Locale.ROOT));
        // ほかの読み上げソフトを使っていたときに決めた声は、いまのソフトでは使わない
        return id != null && softwareOf(id) == (VoiceReader.software() == 3 ? 0 : VoiceReader.software()) ? id : null;
    }

    // ---------------------------------------------------------------- キャラクターの一覧（ソフトから読む）

    private static int softwareOf(int id) {
        return id >= LocalSpeech.JTALK_BASE ? 2 : id >= LocalSpeech.BOUYOMI_BASE ? 1 : 0;
    }

    /** 棒読みちゃん・Open JTalk の声の一覧（ソフトに聞かずに分かる）。 */
    private static Map<String, Map<String, Integer>> localSpeakers() {
        Map<String, Integer> styles = new LinkedHashMap<>();
        if (VoiceReader.software() == 1) {
            for (int i = 0; i < LocalSpeech.BOUYOMI_VOICES.length; i++) {
                styles.put(LocalSpeech.BOUYOMI_VOICES[i], LocalSpeech.BOUYOMI_BASE + 1 + i);
            }
            return Map.of("棒読みちゃん", styles);
        }
        try {
            List<String> names = LocalSpeech.jtalkVoices(VoiceReadingFeature.INSTANCE.openjtalkPath.get());
            for (int i = 0; i < names.size(); i++) {
                styles.putIfAbsent(names.get(i), LocalSpeech.JTALK_BASE + i);
            }
        } catch (java.io.IOException e) {
            return Map.of();
        }
        return Map.of("OpenJTalk", styles);
    }

    private static String where() {
        VoiceReadingFeature f = VoiceReadingFeature.INSTANCE;
        if (VoiceReader.software() == 2) {
            return "Open JTalk";
        }
        if (VoiceReader.software() == 3) {
            return "VOICEVOX CORE";
        }
        return f.webApi.get() ? "api.tts.quest" : f.host.get().trim() + ":" + f.port.get();
    }

    /** Web 版の声の一覧（番号の順に「VOICEVOX:キャラクター（スタイル）」が並ぶ。ポイントを使わない静的なファイル）。 */
    private static final String WEB_SPEAKERS = "https://static.tts.quest/voicevox_speakers_utf8.json";

    private static Map<String, Map<String, Integer>> parseWebSpeakers(String body) {
        Map<String, Map<String, Integer>> all = new LinkedHashMap<>();
        JsonArray arr = JsonParser.parseString(body).getAsJsonArray();
        for (int id = 0; id < arr.size(); id++) {
            if (arr.get(id).isJsonNull()) {
                continue;
            }
            String label = arr.get(id).getAsString();
            if (label.startsWith("VOICEVOX:")) {
                label = label.substring("VOICEVOX:".length());
            }
            int open = label.indexOf('（');
            String name = open > 0 ? label.substring(0, open) : label;
            String style = open > 0 ? label.substring(open + 1) : "ノーマル";
            if (style.endsWith("）")) {
                style = style.substring(0, style.length() - 1);
            }
            all.computeIfAbsent(name, k -> new LinkedHashMap<>()).putIfAbsent(style, id);
        }
        return all;
    }

    private static CompletableFuture<Map<String, Map<String, Integer>>> speakersAsync() {
        if (VoiceReader.localOnly()) {
            return CompletableFuture.supplyAsync(VoiceCommand::localSpeakers);
        }
        if (VoiceReader.software() == 3) {
            return CompletableFuture.supplyAsync(VoxCore::installedSpeakers);
        }
        boolean web = VoiceReadingFeature.INSTANCE.webApi.get();
        String base = web ? WEB_SPEAKERS : "http://" + where();
        long now = System.currentTimeMillis();
        if (base.equals(speakersFrom) && !speakers.isEmpty() && now - speakersTime < 60_000) {
            return CompletableFuture.completedFuture(speakers);
        }
        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
                .followRedirects(HttpClient.Redirect.NORMAL).build();
        return http.sendAsync(HttpRequest.newBuilder(URI.create(web ? base : base + "/speakers")).timeout(Duration.ofSeconds(10)).GET().build(),
                        HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
                .thenApply(res -> {
                    Map<String, Map<String, Integer>> all = new LinkedHashMap<>();
                    if (res.statusCode() == 200 && web) {
                        all = parseWebSpeakers(res.body());
                    } else if (res.statusCode() == 200) {
                        JsonArray arr = JsonParser.parseString(res.body()).getAsJsonArray();
                        for (JsonElement el : arr) {
                            JsonObject sp = el.getAsJsonObject();
                            Map<String, Integer> styles = new LinkedHashMap<>();
                            for (JsonElement st : sp.getAsJsonArray("styles")) {
                                JsonObject s = st.getAsJsonObject();
                                styles.put(s.get("name").getAsString(), s.get("id").getAsInt());
                            }
                            all.put(sp.get("name").getAsString(), styles);
                        }
                    }
                    speakers = all;
                    speakersFrom = base;
                    speakersTime = System.currentTimeMillis();
                    return all;
                })
                .exceptionally(e -> {
                    MinecraftTweak.LOGGER.debug("minEcraft twEEk: could not read /speakers", e);
                    return Map.of();
                });
    }

    // ---------------------------------------------------------------- 保存

    private static Path file() {
        return Minecraft.getInstance().gameDirectory.toPath().resolve("config").resolve(MinecraftTweak.MODID)
                .resolve("voice_players.json");
    }

    private static synchronized Map<String, Integer> overrides() {
        if (overrides == null) {
            overrides = new LinkedHashMap<>();
            try {
                if (Files.isRegularFile(file())) {
                    JsonObject root = JsonParser.parseString(Files.readString(file(), StandardCharsets.UTF_8)).getAsJsonObject();
                    for (String key : root.keySet()) {
                        overrides.put(key.toLowerCase(Locale.ROOT), root.get(key).getAsInt());
                    }
                }
            } catch (Exception e) {
                MinecraftTweak.LOGGER.warn("minEcraft twEEk: could not read {}", file(), e);
            }
        }
        return overrides;
    }

    private static synchronized void save() {
        JsonObject root = new JsonObject();
        overrides().forEach(root::addProperty);
        try {
            Files.createDirectories(file().getParent());
            Files.writeString(file(), GSON.toJson(root), StandardCharsets.UTF_8);
        } catch (Exception e) {
            MinecraftTweak.LOGGER.warn("minEcraft twEEk: could not save {}", file(), e);
        }
    }
}
