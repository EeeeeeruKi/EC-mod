//#file-if VOICE
package com.eeeeeeruki.minecrafttweak.client.voice;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;
import com.eeeeeeruki.minecrafttweak.core.HostSettings;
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

    /** 読む順番待ちの1件。ready があれば、サーバーから届いた声（作らずにそのまま再生）。shared は「みんなに中継する声」。 */
    private record Item(String text, int speaker, Audio ready, boolean shared, String jobId) {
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
    private static volatile long joinedAt;


    private VoiceReader() {
    }

    public static void init(VoiceReadingFeature feature) {
        feature.onDisable(VoiceReader::stop);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, VoiceReader::onPlayerChat);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, VoiceReader::onSystemChat);
        NeoForge.EVENT_BUS.addListener(VoiceReader::onLogout);
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingIn e) -> joinedAt = System.currentTimeMillis());
        VoiceCommand.init();
        com.eeeeeeruki.minecrafttweak.client.FeatureDetailScreen.EXTRA.put(feature.id(), VoxCoreScreen::new);
        com.eeeeeeruki.minecrafttweak.client.FeatureDetailScreen.EXTRA_WHEN.put(feature.id(), () -> software() == 3);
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
        if (!(self ? sb(f.self, "self") : sb(f.others, "others"))) {
            return;
        }
        String text = event.getPlayerChatMessage().signedContent();
        String name = event.getBoundChatType().name().getString();
        String account = accountName(sender);
        // サーバーが読み上げを中継しているときは、声はサーバーの設定だけで決める（自分の声の割り当ては使わない）
        Integer chosen = VoiceRelay.active() && !localOnly() ? null : VoiceCommand.voiceFor(account != null ? account : name);
        int voice = chosen != null ? chosen : self ? si(f.speaker, "speaker") : playerVoice(sender);
        speak(self ? null : name, text, voice, true);
    }

    private static void onSystemChat(ClientChatReceivedEvent.System event) {
        if (event.isCanceled() || event.isOverlay() || !VoiceReadingFeature.on()) {
            return;
        }
        VoiceReadingFeature f = VoiceReadingFeature.INSTANCE;
        Component message = event.getMessage();
        // /seed の結果は数字が長いので、シード値を「省略」と読む
        if (message.getContents() instanceof TranslatableContents seed && "commands.seed.success".equals(seed.getKey())) {
            if (sb(f.system, "system")) {
                speak(null, sb(f.skipSeed, "skip_seed")
                        ? I18n.get("commands.seed.success", I18n.get("minecrafttweak.voice.omitted"))
                        : message.getString(), si(f.speaker, "speaker"), false);
            }
            return;
        }
        if (message.getContents() instanceof TranslatableContents tr && tr.getArgs().length >= 2) {
            // Call AI はささやきの形（「○○ があなたにささやきました: …」）で返事を届ける
            if ("commands.message.display.incoming".equals(tr.getKey())) {
                if (get(f.callAi)) {
                    String ai = argText(tr.getArgs()[0]);
                    Integer chosen = VoiceCommand.voiceFor(ai);
                    speak(ai, argText(tr.getArgs()[1]), chosen != null ? chosen : get(f.aiSpeaker), false);
                }
                return;
            }
            if ("commands.message.display.outgoing".equals(tr.getKey())) {
                if (sb(f.self, "self")) {
                    Integer chosen = VoiceCommand.voiceFor(Minecraft.getInstance().getUser().getName());
                    speak(null, argText(tr.getArgs()[1]), chosen != null ? chosen : si(f.speaker, "speaker"), false);
                }
                return;
            }
        }
        String plain = message.getString();
        // サーバーによっては、プレイヤーのチャットがシステムメッセージ（「<名前> 本文」「名前: 本文」）で届く。
        // その時は名前の部分を分けて、「ユーザー名を読み上げる」の設定どおりにする。
        String[] split = splitSpeaker(plain);
        if (split != null) {
            boolean self = split[0].equalsIgnoreCase(Minecraft.getInstance().getUser().getName());
            if (!(self ? sb(f.self, "self") : sb(f.others, "others"))) {
                return;
            }
            Integer chosen = VoiceRelay.active() && !localOnly() ? null : VoiceCommand.voiceFor(split[0]);
            net.minecraft.client.multiplayer.PlayerInfo who = Minecraft.getInstance().getConnection() == null ? null
                    : Minecraft.getInstance().getConnection().getPlayerInfo(split[0]);
            int voice = chosen != null ? chosen : who != null ? playerVoice(who.getProfile().getId()) : si(f.speaker, "speaker");
            speak(self ? null : split[0], split[1], voice, true);
            return;
        }
        if (sb(f.system, "system")) {
            speak(null, plain, si(f.speaker, "speaker"), sharedSystem(message));
        }
    }

    /** みんなに同じように届くシステムメッセージ（入った・抜けた・死んだ・進捗）か。 */
    private static boolean sharedSystem(Component message) {
        if (message.getContents() instanceof TranslatableContents t) {
            String k = t.getKey();
            return k.startsWith("multiplayer.player.") || k.startsWith("death.") || k.startsWith("chat.type.advancement.");
        }
        return false;
    }

    // 「<名前> 本文」
    private static final Pattern ANGLE_NAME = Pattern.compile("^<([^<>\\s]{1,40})>\\s*");
    // 「[肩書き] 名前: 本文」「名前 » 本文」など（名前はいま入っている人の時だけ）
    private static final Pattern PLAIN_NAME = Pattern.compile(
            "^(?:\\[[^\\]]{1,32}\\]\\s*)*([A-Za-z0-9_]{1,16})\\s*(?::|：|»|›|>>|＞)\\s*");

    /** システムメッセージがプレイヤーのチャットなら {名前, 本文}。そうでなければ null。 */
    private static String[] splitSpeaker(String plain) {
        if (plain == null || plain.isBlank()) {
            return null;
        }
        java.util.regex.Matcher m = ANGLE_NAME.matcher(plain);
        if (m.find() && m.end() < plain.length()) {
            return new String[]{m.group(1), plain.substring(m.end())};
        }
        m = PLAIN_NAME.matcher(plain);
        if (m.find() && m.end() < plain.length() && isOnline(m.group(1))) {
            return new String[]{m.group(1), plain.substring(m.end())};
        }
        return null;
    }

    private static boolean isOnline(String name) {
        Minecraft mc = Minecraft.getInstance();
        return mc.getConnection() != null && mc.getConnection().getPlayerInfo(name) != null;
    }

    private static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        QUEUE.clear();
        stopPlaying();
        VoiceRelay.reset();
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
        if (id == null || !sb(f.voicePerPlayer, "voice_per_player")) {
            return si(f.speaker, "speaker");
        }
        List<Integer> list = new ArrayList<>();
        for (String part : ss(f.voices, "voices").split("[,、\\s]+")) {
            try {
                list.add(Integer.parseInt(part.trim()));
            } catch (NumberFormatException ignored) {
                // 数字でないものは飛ばす
            }
        }
        return list.isEmpty() ? si(f.speaker, "speaker") : list.get(Math.floorMod(id.hashCode(), list.size()));
    }

    // ---------------------------------------------------------------- 読む文を作る

    /** twEEk からのお知らせ（再起動の予告など）を、自分の声で読む（中継はしない）。 */
    public static void announce(String text) {
        if (!VoiceReadingFeature.on() || text == null || text.isBlank()) {
            return;
        }
        speak(null, text, si(VoiceReadingFeature.INSTANCE.speaker, "speaker"), false);
    }

    private static void speak(String name, String text, int speaker, boolean shared) {
        // みんなに見えるチャットは、サーバーで担当が決まっていれば、担当だけが声にして中継する
        boolean relay = false;
        if (shared && VoiceRelay.active() && localOnly()) {
            VoiceRelay.resign(); // ソフトを切り替えた担当は、声を送れないので交代してもらう
            if (VoiceRelay.role() == 3) {
                // サーバーが担当で、文を送る役のとき: みんなの分の文は送って、自分の分は自分のソフトで読む
                String line = line(name, text, true);
                if (!line.isBlank()) {
                    VoiceRelay.sendLine(VoiceRelay.newJobId(), line, sharedSpeaker(speaker));
                }
            }
        } else if (shared && VoiceRelay.active()) {
            int role = VoiceRelay.role();
            if (role == 2 || role == 4) {
                return; // ほかの人かサーバーが担当。声はサーバーから届く
            }
            relay = role == 1 || role == 3;
        }
        String body = line(name, text, relay);
        if (body.isBlank()) {
            return;
        }
        if (relay && VoiceRelay.role() == 3) {
            // サーバーが担当: 文だけサーバーに送る（声はサーバーが作ってみんなに中継する。自分にも届く）
            VoiceRelay.sendLine(VoiceRelay.newJobId(), body, speaker);
            return;
        }
        if (!relay && !usesWebApi() && VoiceRelay.serverSpeaksForMe()) {
            VoiceRelay.sendOwnLine(body, speaker);
            return;
        }
        enqueue(new Item(body, speaker, null, relay, relay ? VoiceRelay.newJobId() : null));
    }

    /** 読む文（辞書・省略・名前を入れたもの）。 */
    private static String line(String name, String text, boolean sharedOut) {
        String body = clean(text, sharedOut);
        if (body.isBlank()) {
            return "";
        }
        VoiceReadingFeature f = VoiceReadingFeature.INSTANCE;
        int max = si(f.maxChars, "max_chars");
        if (body.length() > max) {
            body = body.substring(0, max) + I18n.get("minecrafttweak.voice.cut");
        }
        if (name != null && !name.isBlank() && sb(f.readName, "read_username")) {
            body = clean(name, sharedOut) + "、" + body;
        }
        return body;
    }

    private static void enqueue(Item item) {
        VoiceReadingFeature f = VoiceReadingFeature.INSTANCE;
        while (QUEUE.size() >= Math.max(1, get(f.queue))) {
            QUEUE.pollFirst(); // 古いものから飛ばす
        }
        QUEUE.offerLast(item);
        ensureWorker();
    }

    /** サーバーから届いた声（WAV）を、順番待ちに入れる。 */
    static void enqueueRelayed(byte[] wav) {
        if (!VoiceReadingFeature.on() || localOnly()) {
            return; // 棒読みちゃん・Open JTalk の人は、自分のソフトで読む
        }
        enqueue(new Item(null, 0, new Audio(wav, localGain()), false, null));
    }

    private static float localGain() {
        Minecraft mc = Minecraft.getInstance();
        float master = mc.options == null ? 1f : mc.options.getSoundSourceVolume(SoundSource.MASTER);
        return get(VoiceReadingFeature.INSTANCE.volume) / 100f * master;
    }

    /** ウェブのAPIで声を作る設定か（その人は担当にならない）。 */
    static boolean usesWebApi() {
        return software() == 0 && get(VoiceReadingFeature.INSTANCE.webApi);
    }

    /** 0: VOICEVOX と互換ソフト、1: 棒読みちゃん、2: Open JTalk、3: VOICEVOX CORE（このmodから入れるもの）。 */
    static int software() {
        return get(VoiceReadingFeature.INSTANCE.software);
    }

    /** 自分にだけ聞こえる読み上げソフト（棒読みちゃん・Open JTalk）を使う設定か。担当にはならない。 */
    static boolean localOnly() {
        return software() == 1 || software() == 2;
    }

    /** /voicevox voice で決めた棒読みちゃん・Open JTalk の声は、サーバーでは使えないので、ふつうの声に戻す。 */
    private static int sharedSpeaker(int speaker) {
        return speaker >= LocalSpeech.BOUYOMI_BASE ? si(VoiceReadingFeature.INSTANCE.speaker, "speaker") : speaker;
    }

    /** 棒読みちゃんに送る。鳴らすのも順番待ちも棒読みちゃんがする。 */
    private static void speakBouyomi(Item item) throws Exception {
        VoiceReadingFeature f = VoiceReadingFeature.INSTANCE;
        int s = item.speaker();
        int voice = s > LocalSpeech.BOUYOMI_BASE && s <= LocalSpeech.BOUYOMI_BASE + LocalSpeech.BOUYOMI_VOICES.length
                ? s - LocalSpeech.BOUYOMI_BASE
                : s == si(f.speaker, "speaker") ? get(f.bouyomiVoice)
                : 1 + Math.floorMod(s, LocalSpeech.BOUYOMI_VOICES.length);
        float gain = localGain();
        LocalSpeech.bouyomi(get(f.host).trim(), get(f.bouyomiPort), item.text(), voice,
                gain >= 1f ? -1 : Math.max(0, Math.round(gain * 100)));
    }

    private static Audio synthesizeJTalk(Item item) throws Exception {
        VoiceReadingFeature f = VoiceReadingFeature.INSTANCE;
        int s = item.speaker();
        int voice = s >= LocalSpeech.JTALK_BASE ? s - LocalSpeech.JTALK_BASE
                : s == si(f.speaker, "speaker") ? get(f.openjtalkVoice) - 1 : s;
        byte[] wav = LocalSpeech.jtalk(get(f.openjtalkPath), item.text(), voice, si(f.speed, "speed") / 100.0);
        return wav == null ? null : new Audio(wav, localGain());
    }

    /** エンジンで試し文を作って、かかったミリ秒を返す（作れなければ例外）。 */
    static long benchmark(String text) throws Exception {
        long t0 = System.nanoTime();
        synthesizeEngine(new Item(text, si(VoiceReadingFeature.INSTANCE.speaker, "speaker"), null, true, null), true);
        return (System.nanoTime() - t0) / 1_000_000L;
    }

    private static String clean(String text, boolean sharedOut) {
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
        if (sb(f.skipLinks, "skip_links")) {
            s = URL.matcher(s).replaceAll(java.util.regex.Matcher.quoteReplacement(I18n.get("minecrafttweak.voice.url")));
        }
        if (sb(f.skipCommands, "skip_commands")) {
            s = COMMAND.matcher(s).replaceAll(java.util.regex.Matcher.quoteReplacement(I18n.get("minecrafttweak.voice.command")));
        }
        // みんなに中継する声は、サーバーの辞書だけで読み替える。自分だけで読むときは、自分の辞書も使う
        for (VoiceDictionary.Rule rule : sharedOut ? VoiceDictionary.sharedRules() : VoiceDictionary.localRules()) {
            s = rule.apply(s);
        }
        String laugh = I18n.get("minecrafttweak.voice.laugh");
        s = LAUGH.matcher(s).replaceAll(java.util.regex.Matcher.quoteReplacement(laugh));
        s = LAUGH_END.matcher(s).replaceAll(java.util.regex.Matcher.quoteReplacement(laugh));
        return s.trim();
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
                Audio audio = prepare(item);
                if (audio != null) {
                    play(audio);
                }
            } catch (Exception e) {
                if (item.shared()) {
                    VoiceRelay.uploadFail(item.jobId());
                }
                reportError(e);
            }
        }
    }

    /** 再生する声を用意する。届いた声はそのまま。みんなに中継する声は、作ってサーバーに送ってから再生する。 */
    private static Audio prepare(Item item) throws Exception {
        if (item.ready() != null) {
            return item.ready();
        }
        if (item.shared()) {
            long t0 = System.nanoTime();
            Audio raw = synthesizeEngine(item, true);
            long ms = (System.nanoTime() - t0) / 1_000_000L;
            VoiceRelay.upload(item.jobId(), raw.wav(), VoiceRelay.normalized(ms, item.text().length()));
            return new Audio(raw.wav(), localGain());
        }
        return synthesize(item);
    }

    private static Audio synthesize(Item item) throws Exception {
        if (software() == 1) {
            speakBouyomi(item);
            return null;
        }
        if (software() == 2) {
            return synthesizeJTalk(item);
        }
        VoiceReadingFeature f = VoiceReadingFeature.INSTANCE;
        if (http == null) {
            http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
                    .followRedirects(HttpClient.Redirect.NORMAL).build();
        }
        if (usesWebApi()) {
            return synthesizeWeb(item);
        }
        return synthesizeEngine(item, false);
    }

    /** 自分のPCのエンジンで声を作る。neutral なら音量は入れない（みんなに送る声。音量は聞く人が決める）。 */
    private static Audio synthesizeEngine(Item item, boolean neutral) throws Exception {
        VoiceReadingFeature f = VoiceReadingFeature.INSTANCE;
        if (software() == 3) {
            return new Audio(VoxCore.synthesize(item.text(), item.speaker(), si(f.speed, "speed")), neutral ? 1f : localGain());
        }
        if (http == null) {
            http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
                    .followRedirects(HttpClient.Redirect.NORMAL).build();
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
        json.addProperty("speedScale", si(f.speed, "speed") / 100.0);
        Minecraft mc = Minecraft.getInstance();
        float master = mc.options == null ? 1f : mc.options.getSoundSourceVolume(SoundSource.MASTER);
        json.addProperty("volumeScale", neutral ? 1.0 : get(f.volume) / 100.0 * master);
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
                + "&speed=" + (si(f.speed, "speed") / 100.0)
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
        VoxCore.stop();
    }

    /** 声を作れなかったとき、チャットに知らせる（1分に1回まで）。 */
    private static void reportError(Exception e) {
        long now = System.currentTimeMillis();
        // サーバーに入った直後は、サーバーが読み上げを中継するかどうかがまだ届いていないので、知らせない
        if (HostSettings.onRemoteServer() && now - joinedAt < 15_000) {
            return;
        }
        if (now - lastError < 60_000) {
            return;
        }
        lastError = now;
        MinecraftTweak.LOGGER.warn("minEcraft twEEk: voice reading failed", e);
        VoiceReadingFeature f = VoiceReadingFeature.INSTANCE;
        if (e instanceof LocalSpeech.MissingException missing) {
            tell(Component.translatable("minecrafttweak.voice.openjtalk_" + missing.what));
            return;
        }
        if (software() == 3) {
            tell(Component.translatable(e instanceof VoxCore.MissingException ? "minecrafttweak.voice.core.missing"
                    : "minecrafttweak.voice.core.error"));
            return;
        }
        if (software() == 2) {
            tell(Component.translatable("minecrafttweak.voice.openjtalk_failed"));
            return;
        }
        if (software() == 1) {
            tell(Component.translatable("minecrafttweak.voice.bouyomi_error", get(f.host).trim() + ":" + get(f.bouyomiPort)));
            return;
        }
        String where = !get(f.webApi) ? get(f.host).trim() + ":" + get(f.port)
                : !get(f.apiKey).trim().isEmpty() && get(f.fastApi) ? "deprecatedapis.tts.quest" : "api.tts.quest";
        String reason = e.getMessage() == null ? "" : e.getMessage();
        if (!get(f.webApi) && VoiceRelay.dependsOnServer()) {
            // サーバー側で作る設定なので、自分のPCのソフトを起動するようには言わない
            Minecraft mc1 = Minecraft.getInstance();
            mc1.execute(() -> {
                if (mc1.gui != null) {
                    mc1.gui.getChat().addMessage(Component.translatable("minecrafttweak.voice.server_down")
                            .withStyle(ChatFormatting.GRAY));
                }
            });
            return;
        }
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

    private static void tell(Component text) {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            if (mc.gui != null) {
                mc.gui.getChat().addMessage(text.copy().withStyle(ChatFormatting.GRAY));
            }
        });
    }

    private static boolean follow() {
        return HostSettings.onRemoteServer() && HostSettings.active();
    }

    /** サーバーが決める設定（サーバーにこのmodがあって、ほかの人のサーバーに入っているときはサーバーの値。そうでなければ自分の設定）。 */
    private static boolean sb(com.eeeeeeruki.minecrafttweak.platform.ModConfigSpec.BooleanValue v, String id) {
        if (follow()) {
            String t = HostSettings.text("voice_reading", id);
            if (t != null) {
                return "t".equals(t);
            }
        }
        return v.get();
    }

    private static int si(com.eeeeeeruki.minecrafttweak.platform.ModConfigSpec.IntValue v, String id) {
        if (follow()) {
            String t = HostSettings.text("voice_reading", id);
            if (t != null) {
                try {
                    return Integer.parseInt(t.trim());
                } catch (NumberFormatException ignored) {
                    // サーバーの値が読めなければ自分の設定
                }
            }
        }
        return v.get();
    }

    private static String ss(com.eeeeeeruki.minecrafttweak.platform.ModConfigSpec.ConfigValue<String> v, String id) {
        if (follow()) {
            String t = HostSettings.text("voice_reading", id);
            if (t != null) {
                return t;
            }
        }
        return v.get();
    }

    private static <T> T get(com.eeeeeeruki.minecrafttweak.platform.ModConfigSpec.ConfigValue<T> value) {
        return value.get();
    }
}
