//#file-if VOICE
package com.eeeeeeruki.minecrafttweak.client.voice;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;
import com.eeeeeeruki.minecrafttweak.feature.client.VoiceReadingFeature;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.sounds.SoundSource;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.common.NeoForge;

import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.Clip;
import javax.sound.sampled.LineEvent;
import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingDeque;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * チャットの読み上げ（VOICEVOX と互換ソフト）。
 * 届いたチャットを読む文にして順番待ちに入れ、別のスレッドで「audio_query → synthesis」の順に頼んで、
 * 返ってきた WAV をこのmodで再生する（ゲームは止めない）。
 */
public final class VoiceReader {
    // チャットの追加機能（ChatFormat）と同じ決まり: リンクと、空白のあとの「/英字」から行の終わりまでのコマンド
    private static final Pattern URL = Pattern.compile("https?://[!-~&&[^<>\"'()]]+");
    // 前が空白・文の頭・日本語などの「/英字」。名前のすぐ後ろに日本語が続くなら名前まで、そうでなければ行の終わりまで
    private static final Pattern COMMAND = Pattern.compile(
            "(?<=^|\\s|[^\\x00-\\x7F])/[A-Za-z][A-Za-z0-9_:.\\-]*(?=[^\\x00-\\x7F])(?!\\s)|(?<=^|\\s|[^\\x00-\\x7F])/\\p{L}[^\\n]*");
    private static final Pattern LAUGH = Pattern.compile("(?<![A-Za-z])[wWｗＷ]{2,}(?![A-Za-z])");
    private static final Pattern LAUGH_END = Pattern.compile("(?<=[^A-Za-z0-9\\s])[wｗ]$");

    private record Item(String text, int speaker) {
    }

    private record Rule(String from, String to) {
    }

    /** 作ってもらった声（WAV）と、再生するときの音量の倍率。 */
    private record Audio(byte[] wav, float gain) {
    }

    private static final String WEB_SYNTHESIS = "https://api.tts.quest/v3/voicevox/synthesis";
    private static final String WEB_FAST = "https://deprecatedapis.tts.quest/v2/voicevox/audio/";

    private static final LinkedBlockingDeque<Item> QUEUE = new LinkedBlockingDeque<>();
    private static HttpClient http;
    private static Thread worker;
    private static volatile Clip playing;
    private static long lastError;

    private static List<Rule> dictionary = new ArrayList<>();
    private static long dictionaryTime = -1;

    private VoiceReader() {
    }

    public static void init(VoiceReadingFeature feature) {
        feature.onDisable(VoiceReader::stop);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, VoiceReader::onPlayerChat);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, VoiceReader::onSystemChat);
        NeoForge.EVENT_BUS.addListener(VoiceReader::onLogout);
        VoiceCommand.init();
    }

    // ---------------------------------------------------------------- 受け取る

    private static void onPlayerChat(ClientChatReceivedEvent.Player event) {
        if (event.isCanceled() || !VoiceReadingFeature.on()) {
            return;
        }
        VoiceReadingFeature f = VoiceReadingFeature.INSTANCE;
        Minecraft mc = Minecraft.getInstance();
        UUID sender = event.getSender();
        boolean self = mc.player != null && mc.player.getUUID().equals(sender);
        if (!(self ? get(f.self) : get(f.others))) {
            return;
        }
        String text = event.getPlayerChatMessage().signedContent();
        String name = event.getBoundChatType().name().getString();
        String account = accountName(sender);
        Integer chosen = VoiceCommand.voiceFor(account != null ? account : name);
        int voice = chosen != null ? chosen : self ? get(f.speaker) : playerVoice(sender);
        speak(self ? null : name, text, voice);
    }

    private static void onSystemChat(ClientChatReceivedEvent.System event) {
        if (event.isCanceled() || event.isOverlay() || !VoiceReadingFeature.on()) {
            return;
        }
        VoiceReadingFeature f = VoiceReadingFeature.INSTANCE;
        Component message = event.getMessage();
        // /seed の結果は数字が長いので、シード値を「省略」と読む
        if (message.getContents() instanceof TranslatableContents seed && "commands.seed.success".equals(seed.getKey())) {
            if (get(f.system)) {
                speak(null, get(f.skipSeed)
                        ? I18n.get("commands.seed.success", I18n.get("minecrafttweak.voice.omitted"))
                        : message.getString(), get(f.speaker));
            }
            return;
        }
        if (message.getContents() instanceof TranslatableContents tr && tr.getArgs().length >= 2) {
            // Call AI はささやきの形（「○○ があなたにささやきました: …」）で返事を届ける
            if ("commands.message.display.incoming".equals(tr.getKey())) {
                if (get(f.callAi)) {
                    String ai = argText(tr.getArgs()[0]);
                    Integer chosen = VoiceCommand.voiceFor(ai);
                    speak(ai, argText(tr.getArgs()[1]), chosen != null ? chosen : get(f.aiSpeaker));
                }
                return;
            }
            if ("commands.message.display.outgoing".equals(tr.getKey())) {
                if (get(f.self)) {
                    Integer chosen = VoiceCommand.voiceFor(Minecraft.getInstance().getUser().getName());
                    speak(null, argText(tr.getArgs()[1]), chosen != null ? chosen : get(f.speaker));
                }
                return;
            }
        }
        if (get(f.system)) {
            speak(null, message.getString(), get(f.speaker));
        }
    }

    private static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        QUEUE.clear();
        stopPlaying();
    }

    /** UUID からアカウント名（/voicevox voice で決めた声を探すのに使う）。 */
    private static String accountName(UUID id) {
        Minecraft mc = Minecraft.getInstance();
        if (id == null || mc.getConnection() == null) {
            return null;
        }
        net.minecraft.client.multiplayer.PlayerInfo info = mc.getConnection().getPlayerInfo(id);
        return info == null ? null : info.getProfile().getName();
    }

    private static String argText(Object arg) {
        return arg instanceof Component c ? c.getString() : String.valueOf(arg);
    }

    private static int playerVoice(UUID id) {
        VoiceReadingFeature f = VoiceReadingFeature.INSTANCE;
        if (id == null || !get(f.voicePerPlayer)) {
            return get(f.speaker);
        }
        List<Integer> list = new ArrayList<>();
        for (String part : get(f.voices).split("[,、\\s]+")) {
            try {
                list.add(Integer.parseInt(part.trim()));
            } catch (NumberFormatException ignored) {
                // 数字でないものは飛ばす
            }
        }
        return list.isEmpty() ? get(f.speaker) : list.get(Math.floorMod(id.hashCode(), list.size()));
    }

    // ---------------------------------------------------------------- 読む文を作る

    private static void speak(String name, String text, int speaker) {
        String body = clean(text);
        if (body.isBlank()) {
            return;
        }
        VoiceReadingFeature f = VoiceReadingFeature.INSTANCE;
        int max = get(f.maxChars);
        if (body.length() > max) {
            body = body.substring(0, max) + I18n.get("minecrafttweak.voice.cut");
        }
        if (name != null && !name.isBlank() && get(f.readName)) {
            body = clean(name) + "、" + body;
        }
        while (QUEUE.size() >= Math.max(1, get(f.queue))) {
            QUEUE.pollFirst(); // 古いものから飛ばす
        }
        QUEUE.offerLast(new Item(body, speaker));
        ensureWorker();
    }

    private static String clean(String text) {
        if (text == null) {
            return "";
        }
        String s = ChatFormatting.stripFormatting(text);
        if (s == null) {
            return "";
        }
//#if STREAMER
        s = com.eeeeeeruki.minecrafttweak.client.streamer.StreamerMode.filter(s); // 配信者モードの名前で読む
//#endif
        VoiceReadingFeature f = VoiceReadingFeature.INSTANCE;
        if (get(f.skipLinks)) {
            s = URL.matcher(s).replaceAll(java.util.regex.Matcher.quoteReplacement(I18n.get("minecrafttweak.voice.url")));
        }
        if (get(f.skipCommands)) {
            s = COMMAND.matcher(s).replaceAll(java.util.regex.Matcher.quoteReplacement(I18n.get("minecrafttweak.voice.command")));
        }
        for (Rule rule : dictionary()) {
            s = s.replace(rule.from(), rule.to());
        }
        String laugh = I18n.get("minecrafttweak.voice.laugh");
        s = LAUGH.matcher(s).replaceAll(java.util.regex.Matcher.quoteReplacement(laugh));
        s = LAUGH_END.matcher(s).replaceAll(java.util.regex.Matcher.quoteReplacement(laugh));
        return s.trim();
    }

    /** 読み替えの辞書（config/minecrafttweak/voice_dictionary.txt。「読み替え前=読み替え後」を1行ずつ）。 */
    private static synchronized List<Rule> dictionary() {
        Path file = Minecraft.getInstance().gameDirectory.toPath().resolve("config").resolve(MinecraftTweak.MODID)
                .resolve("voice_dictionary.txt");
        try {
            if (!Files.exists(file)) {
                Files.createDirectories(file.getParent());
                Files.writeString(file, I18n.get("minecrafttweak.voice.dictionary_header").replace("\\n", "\n") + "\n",
                        StandardCharsets.UTF_8);
            }
            long time = Files.getLastModifiedTime(file).toMillis();
            if (time != dictionaryTime) {
                dictionaryTime = time;
                List<Rule> rules = new ArrayList<>();
                for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                    if (line.isBlank() || line.startsWith("#")) {
                        continue;
                    }
                    int eq = line.indexOf('=');
                    if (eq > 0) {
                        rules.add(new Rule(line.substring(0, eq), line.substring(eq + 1)));
                    }
                }
                rules.sort((a, b) -> Integer.compare(b.from().length(), a.from().length()));
                dictionary = rules;
            }
        } catch (Exception e) {
            MinecraftTweak.LOGGER.debug("minEcraft twEEk: could not read the voice dictionary", e);
        }
        return dictionary;
    }

    // ---------------------------------------------------------------- 声を作って再生する（別スレッド）

    private static synchronized void ensureWorker() {
        if (worker != null && worker.isAlive()) {
            return;
        }
        worker = new Thread(VoiceReader::run, "minEcraft twEEk voice");
        worker.setDaemon(true);
        worker.start();
    }

    private static void run() {
        while (true) {
            Item item;
            try {
                item = QUEUE.pollFirst(60, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                return;
            }
            if (item == null) {
                return; // しばらく何もなければスレッドを閉じる（次に読む時にまた作る）
            }
            if (!VoiceReadingFeature.on()) {
                QUEUE.clear();
                return;
            }
            try {
                play(synthesize(item));
            } catch (Exception e) {
                reportError(e);
            }
        }
    }

    private static Audio synthesize(Item item) throws Exception {
        VoiceReadingFeature f = VoiceReadingFeature.INSTANCE;
        if (http == null) {
            http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
                    .followRedirects(HttpClient.Redirect.NORMAL).build();
        }
        if (get(f.webApi)) {
            return synthesizeWeb(item);
        }
        String base = "http://" + get(f.host).trim() + ":" + get(f.port);
        String query = "?text=" + URLEncoder.encode(item.text(), StandardCharsets.UTF_8) + "&speaker=" + item.speaker();
        HttpResponse<String> q = http.send(HttpRequest.newBuilder(URI.create(base + "/audio_query" + query))
                        .timeout(Duration.ofSeconds(20)).POST(HttpRequest.BodyPublishers.noBody()).build(),
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (q.statusCode() != 200) {
            throw new IllegalStateException("audio_query " + q.statusCode());
        }
        JsonObject json = JsonParser.parseString(q.body()).getAsJsonObject();
        json.addProperty("speedScale", get(f.speed) / 100.0);
        Minecraft mc = Minecraft.getInstance();
        float master = mc.options == null ? 1f : mc.options.getSoundSourceVolume(SoundSource.MASTER);
        json.addProperty("volumeScale", get(f.volume) / 100.0 * master);
        HttpResponse<byte[]> wav = http.send(HttpRequest.newBuilder(URI.create(base + "/synthesis?speaker=" + item.speaker()))
                        .timeout(Duration.ofSeconds(60)).header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(json.toString(), StandardCharsets.UTF_8)).build(),
                HttpResponse.BodyHandlers.ofByteArray());
        if (wav.statusCode() != 200) {
            throw new IllegalStateException("synthesis " + wav.statusCode());
        }
        return new Audio(wav.body(), 1f);
    }

    /**
     * Web 版 VOICEVOX API（TTS QUEST v3）。合成を頼んで、できあがるのを待ってから WAV を取りに行く。
     * キーは URL に入れず、フォームで送る（ログにも出さない）。速さはこのAPIでは変えられない。
     */
    private static Audio synthesizeWeb(Item item) throws Exception {
        VoiceReadingFeature f = VoiceReadingFeature.INSTANCE;
        String key = get(f.apiKey).trim();
        if (!key.isEmpty() && get(f.fastApi)) {
            return synthesizeFast(item, key);
        }
        String form = "speaker=" + item.speaker() + "&text=" + URLEncoder.encode(item.text(), StandardCharsets.UTF_8)
                + (key.isEmpty() ? "" : "&key=" + URLEncoder.encode(key, StandardCharsets.UTF_8));
        JsonObject res = null;
        for (int attempt = 0; attempt < 3 && res == null; attempt++) {
            HttpResponse<String> r = http.send(HttpRequest.newBuilder(URI.create(WEB_SYNTHESIS))
                            .timeout(Duration.ofSeconds(20)).header("Content-Type", "application/x-www-form-urlencoded")
                            .POST(HttpRequest.BodyPublishers.ofString(form, StandardCharsets.UTF_8)).build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            JsonObject j = JsonParser.parseString(r.body()).getAsJsonObject();
            if (r.statusCode() == 429) {
                int wait = j.has("retryAfter") ? j.get("retryAfter").getAsInt() : 2;
                Thread.sleep(Math.max(1, Math.min(wait, 10)) * 1000L); // 混んでいるので待ってから送り直す
                continue;
            }
            if (!j.has("success") || !j.get("success").getAsBoolean()) {
                throw new IllegalStateException("web synthesis " + r.statusCode()
                        + (j.has("errorMessage") ? " " + j.get("errorMessage").getAsString() : ""));
            }
            res = j;
        }
        if (res == null) {
            throw new IllegalStateException("web synthesis: busy");
        }
        String statusUrl = res.get("audioStatusUrl").getAsString();
        String wavUrl = res.get("wavDownloadUrl").getAsString();
        long end = System.currentTimeMillis() + 60_000;
        while (true) {
            HttpResponse<String> st = http.send(HttpRequest.newBuilder(URI.create(statusUrl)).timeout(Duration.ofSeconds(10))
                    .GET().build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (st.statusCode() == 200) {
                JsonObject j = JsonParser.parseString(st.body()).getAsJsonObject();
                if (j.has("isAudioError") && j.get("isAudioError").getAsBoolean()) {
                    throw new IllegalStateException("web synthesis failed");
                }
                if (j.has("isAudioReady") && j.get("isAudioReady").getAsBoolean()) {
                    break;
                }
            }
            if (System.currentTimeMillis() > end) {
                throw new IllegalStateException("web synthesis timed out");
            }
            Thread.sleep(500);
        }
        HttpResponse<byte[]> wav = http.send(HttpRequest.newBuilder(URI.create(wavUrl)).timeout(Duration.ofSeconds(30))
                .GET().build(), HttpResponse.BodyHandlers.ofByteArray());
        if (wav.statusCode() != 200) {
            throw new IllegalStateException("web wav " + wav.statusCode());
        }
        Minecraft mc = Minecraft.getInstance();
        float master = mc.options == null ? 1f : mc.options.getSoundSourceVolume(SoundSource.MASTER);
        return new Audio(wav.body(), get(f.volume) / 100f * master);
    }

    /**
     * Web 版 VOICEVOX API（高速、su-shiki.com）。キーが必要で、1回に 1500 + 100×文字数 のポイントを使う。
     * WAV がそのまま返ってくる。失敗したときは JSON（errorMessage）が返ってくる。
     */
    private static Audio synthesizeFast(Item item, String key) throws Exception {
        VoiceReadingFeature f = VoiceReadingFeature.INSTANCE;
        String form = "key=" + URLEncoder.encode(key, StandardCharsets.UTF_8)
                + "&speaker=" + item.speaker()
                + "&speed=" + (get(f.speed) / 100.0)
                + "&text=" + URLEncoder.encode(item.text(), StandardCharsets.UTF_8);
        HttpResponse<byte[]> r = http.send(HttpRequest.newBuilder(URI.create(WEB_FAST))
                        .timeout(Duration.ofSeconds(30)).header("Content-Type", "application/x-www-form-urlencoded")
                        .POST(HttpRequest.BodyPublishers.ofString(form, StandardCharsets.UTF_8)).build(),
                HttpResponse.BodyHandlers.ofByteArray());
        byte[] body = r.body();
        boolean wav = body.length > 12 && body[0] == 'R' && body[1] == 'I' && body[2] == 'F' && body[3] == 'F';
        if (r.statusCode() != 200 || !wav) {
            String reason = "";
            try {
                JsonObject j = JsonParser.parseString(new String(body, StandardCharsets.UTF_8)).getAsJsonObject();
                reason = j.has("errorMessage") ? j.get("errorMessage").getAsString() : "";
            } catch (RuntimeException ignored) {
                // JSON でなければ理由は分からない
            }
            throw new IllegalStateException("fast web api " + r.statusCode() + " " + reason);
        }
        Minecraft mc = Minecraft.getInstance();
        float master = mc.options == null ? 1f : mc.options.getSoundSourceVolume(SoundSource.MASTER);
        return new Audio(body, get(f.volume) / 100f * master);
    }

    private static void play(Audio audio) throws Exception {
        try (AudioInputStream in = AudioSystem.getAudioInputStream(new BufferedInputStream(new ByteArrayInputStream(audio.wav())))) {
            Clip clip = AudioSystem.getClip();
            CountDownLatch done = new CountDownLatch(1);
            clip.addLineListener(e -> {
                if (e.getType() == LineEvent.Type.STOP || e.getType() == LineEvent.Type.CLOSE) {
                    done.countDown();
                }
            });
            clip.open(in);
            if (audio.gain() != 1f && clip.isControlSupported(javax.sound.sampled.FloatControl.Type.MASTER_GAIN)) {
                javax.sound.sampled.FloatControl gain =
                        (javax.sound.sampled.FloatControl) clip.getControl(javax.sound.sampled.FloatControl.Type.MASTER_GAIN);
                float db = audio.gain() <= 0.0001f ? gain.getMinimum() : (float) (20 * Math.log10(audio.gain()));
                gain.setValue(Math.max(gain.getMinimum(), Math.min(gain.getMaximum(), db)));
            }
            playing = clip;
            clip.start();
            done.await(2, TimeUnit.MINUTES);
            playing = null;
            clip.close();
        }
    }

    private static void stopPlaying() {
        Clip clip = playing;
        if (clip != null) {
            clip.stop();
        }
    }

    /** 機能をオフにしたとき: 待っている分を捨てて、読んでいる途中のものも止める。 */
    public static void stop() {
        QUEUE.clear();
        stopPlaying();
    }

    /** 声を作れなかったとき、チャットに知らせる（1分に1回まで）。 */
    private static void reportError(Exception e) {
        MinecraftTweak.LOGGER.debug("minEcraft twEEk: voice reading failed", e);
        long now = System.currentTimeMillis();
        if (now - lastError < 60_000) {
            return;
        }
        lastError = now;
        VoiceReadingFeature f = VoiceReadingFeature.INSTANCE;
        String where = !get(f.webApi) ? get(f.host).trim() + ":" + get(f.port)
                : !get(f.apiKey).trim().isEmpty() && get(f.fastApi) ? "deprecatedapis.tts.quest" : "api.tts.quest";
        String reason = e.getMessage() == null ? "" : e.getMessage();
        if (reason.contains("notEnoughPoints") || reason.contains("invalidApiKey")) {
            Minecraft mc0 = Minecraft.getInstance();
            String key = reason.contains("notEnoughPoints") ? "minecrafttweak.voice.error_points" : "minecrafttweak.voice.error_key";
            mc0.execute(() -> {
                if (mc0.gui != null) {
                    mc0.gui.getChat().addMessage(Component.translatable(key).withStyle(ChatFormatting.GRAY));
                }
            });
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            if (mc.gui != null) {
                mc.gui.getChat().addMessage(Component.translatable("minecrafttweak.voice.error", where)
                        .withStyle(ChatFormatting.GRAY));
            }
        });
    }

    private static <T> T get(com.eeeeeeruki.minecrafttweak.platform.ModConfigSpec.ConfigValue<T> value) {
        return value.get();
    }
}
