//#file-if VOICE
package com.eeeeeeruki.minecrafttweak.server.voice;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;
import com.eeeeeeruki.minecrafttweak.feature.client.VoiceReadingFeature;
import com.eeeeeeruki.minecrafttweak.network.VoiceNetwork;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;
import com.eeeeeeruki.minecrafttweak.network.VoiceAudio;

/**
 * 読み上げのサーバー側。
 * - 声を作る「担当」を決める。担当は、エンジンが動いているプレイヤーのうち、測った速さがいちばん速い人。
 *   担当が抜けた・失敗が続いた・遅くなったときは、次に速い人に交代する。
 * - 担当が作った声（音声）を、このmodが入っているほかのプレイヤー全員に中継する。
 * - サーバーの辞書（config/minecrafttweak/voice_dictionary_server.txt）を持ち、OP（レベル3以上）が変えられる。
 * 読み上げの設定そのもの（読む相手・声・文字数など）は、twEEk の設定（ホストの設定）で配る。
 */
public final class VoiceServer {
    private VoiceServer() {
    }

    private static final class Cand {
        boolean ready;
        int score = Integer.MAX_VALUE;
        int failures;
    }

    private static final Object LOCK = new Object();
    private static final Map<UUID, Cand> CANDS = new LinkedHashMap<>();
    private static final Set<UUID> LISTENERS = new LinkedHashSet<>();
    private static UUID worker;
    /** サーバー自身（エンジンが動いていれば担当の候補になる）。 */
    private static final UUID SERVER = new UUID(0, 0);
    private static final Cand SERVER_CAND = new Cand();
    /** サーバーが担当のとき、読む文をサーバーに送る役のプレイヤー。 */
    private static UUID reporter;
    private static volatile MinecraftServer serverRef;
    private static long lastServerBench;
    private static final String TEST_TEXT = "テストです。これは速さを測るための文です。";
    private static final ExecutorService SYNTH = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "minEcraft twEEk voice server engine");
        t.setDaemon(true);
        return t;
    });
    private static final ScheduledExecutorService LATER = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "minEcraft twEEk voice server rebench");
        t.setDaemon(true);
        return t;
    });
    private static final AtomicInteger PENDING = new AtomicInteger();
    /** クライアントに知らせたサーバーのエンジンの状態（0: 使わない、1: つながらない、2: 使える）。 */
    private static int sentEngine = -1;
    private static boolean engineDownLogged;
    private static long lastSynthWarn;
    private static boolean watching;

    private static final Map<String, String> DICT = new LinkedHashMap<>();
    private static boolean dictLoaded;
    private static final int DICT_MAX = 5000;
    private static final int WORD_MAX = 200;
    private static final int MAX_CHUNKS = 200;

    private static boolean active() {
        VoiceReadingFeature f = VoiceReadingFeature.INSTANCE;
        return f != null && f.available() && f.isEnabled();
    }

    private static boolean isOp(ServerPlayer p) {
        return p.hasPermissions(3);
    }

    // ---------------------------------------------------------------- 入る・抜ける

    public static void onLogin(ServerPlayer player) {
        synchronized (LOCK) {
            serverRef = player.getServer();
            watch();
            if (active()) {
                join(player);
            }
        }
    }

    /**
     * 読み上げを配る相手に加える（LOCK の中で呼ぶ）。入った時に読み上げがオフでも、
     * あとからオンになった時に watch() がここを呼ぶので、入り直さなくても声が届く。
     */
    private static void join(ServerPlayer player) {
        if (LISTENERS.contains(player.getUUID()) || !player.connection.hasChannel(VoiceNetwork.Dict.TYPE)) {
            return;
        }
        loadDict();
        LISTENERS.add(player.getUUID());
        MinecraftTweak.LOGGER.info("[twEEk] voice reading: relaying to {} ({} player(s))",
                player.getGameProfile().getName(), LISTENERS.size());
        VoiceNetwork.toPlayer(player, new VoiceNetwork.Dict(dictJson(player)));
        VoiceNetwork.toPlayer(player, new VoiceNetwork.Role(stateFor(player.getUUID())));
        benchServer(false);
        reelect(player.getServer());
    }

    public static void onLogout(ServerPlayer player) {
        MinecraftServer server = player.getServer();
        synchronized (LOCK) {
            UUID id = player.getUUID();
            LISTENERS.remove(id);
            CANDS.remove(id);
            if (id.equals(worker)) {
                worker = null;
            }
            reelect(server);
        }
    }

    // ---------------------------------------------------------------- 担当

    /** プレイヤーから「声を作れる／作れない」と、測った速さ（20文字の試し文を作るのにかかったミリ秒）。 */
    public static void onStatus(ServerPlayer player, boolean ready, int ms) {
        if (!active()) {
            return;
        }
        synchronized (LOCK) {
            if (!LISTENERS.contains(player.getUUID())) {
                return;
            }
            boolean known = CANDS.containsKey(player.getUUID());
            Cand c = CANDS.computeIfAbsent(player.getUUID(), k -> new Cand());
            if (!known || c.ready != ready) {
                MinecraftTweak.LOGGER.info("[twEEk] voice reading: {} {} generate voices{}",
                        player.getGameProfile().getName(), ready ? "can" : "cannot", ready ? " (" + ms + " ms)" : "");
            }
            c.ready = ready;
            c.failures = 0;
            c.score = ready ? Math.max(1, Math.min(600_000, ms)) : Integer.MAX_VALUE;
            reelect(player.getServer());
        }
    }

    private static int stateFor(UUID id) {
        if (worker == null) {
            return 0;
        }
        if (worker.equals(SERVER)) {
            return id.equals(reporter) ? 3 : 4;
        }
        return worker.equals(id) ? 1 : 2;
    }

    /** 設定で、このプレイヤーが声を作る担当になってよいか（全員 / OP / ホワイトリスト）。 */
    private static boolean mayWork(UUID id) {
        VoiceReadingFeature f = VoiceReadingFeature.INSTANCE;
        if (f == null || f.workerEveryone.get()) {
            return true;
        }
        MinecraftServer server = serverRef;
        ServerPlayer p = server == null ? null : server.getPlayerList().getPlayer(id);
        if (p == null) {
            return false;
        }
        if (server.isSingleplayerOwner(p.getGameProfile())) {
            return true; // ワールドを開いている本人
        }
        if (f.workerOps.get() && server.getPlayerList().isOp(p.getGameProfile())) {
            return true;
        }
        return f.workerWhitelist.get() && server.getPlayerList().getWhiteList().isWhiteListed(p.getGameProfile());
    }

    /** いちばん速い人（かサーバー）を担当にする。いまの担当より2割以上速い人がいるときだけ交代する（行ったり来たりしないように）。 */
    private static void reelect(MinecraftServer server) {
        if (server != null) {
            serverRef = server;
        }
        VoiceReadingFeature feature = VoiceReadingFeature.INSTANCE;
        boolean lottery = feature != null && feature.workerLottery.get();
        // 担当になれる候補（準備ができていて、設定で許された人。サーバーのエンジンも入る）
        java.util.List<UUID> pool = new java.util.ArrayList<>();
        java.util.Map<UUID, Integer> scores = new java.util.HashMap<>();
        if (SERVER_CAND.ready && VoiceEngine.enabled() && !LISTENERS.isEmpty()) {
            pool.add(SERVER);
            scores.put(SERVER, SERVER_CAND.score);
        }
        for (Map.Entry<UUID, Cand> e : CANDS.entrySet()) {
            Cand c = e.getValue();
            if (c.ready && LISTENERS.contains(e.getKey()) && mayWork(e.getKey())) {
                pool.add(e.getKey());
                scores.put(e.getKey(), c.score);
            }
        }
        UUID best = null;
        int bestScore = Integer.MAX_VALUE;
        for (UUID id : pool) {
            if (scores.get(id) < bestScore) {
                best = id;
                bestScore = scores.get(id);
            }
        }
        Cand cur = worker == null ? null : worker.equals(SERVER) ? SERVER_CAND : CANDS.get(worker);
        boolean curOk = cur != null && cur.ready && pool.contains(worker);
        if (curOk) {
            if (lottery) {
                best = worker; // 抽選のときは、いまの担当が使えるあいだは替えない
            } else if (best != null && !best.equals(worker) && !(bestScore < cur.score * 0.8)) {
                best = worker; // 差が小さいうちは、いまの担当のまま
            }
        } else if (lottery && !pool.isEmpty()) {
            // 抽選: 遅くない人の中から選ぶ（みんな遅いときは全員から）
            int slow = feature.slowMs.get();
            java.util.List<UUID> fine = new java.util.ArrayList<>();
            for (UUID id : pool) {
                if (scores.get(id) <= slow) {
                    fine.add(id);
                }
            }
            java.util.List<UUID> from = fine.isEmpty() ? pool : fine;
            best = from.get(java.util.concurrent.ThreadLocalRandom.current().nextInt(from.size()));
        }
        UUID oldWorker = worker;
        UUID oldReporter = reporter;
        worker = best;
        if (SERVER.equals(worker)) {
            if (reporter == null || !LISTENERS.contains(reporter)) {
                // 読む文を送る役も、できるだけ担当になってよい人に任せる
                reporter = LISTENERS.stream().filter(VoiceServer::mayWork).findFirst()
                        .orElse(LISTENERS.isEmpty() ? null : LISTENERS.iterator().next());
            }
        } else {
            reporter = null;
        }
        boolean changed = !java.util.Objects.equals(oldWorker, worker) || !java.util.Objects.equals(oldReporter, reporter);
        if (changed) {
            if (server != null) {
                for (UUID id : LISTENERS) {
                    ServerPlayer p = server.getPlayerList().getPlayer(id);
                    if (p != null) {
                        VoiceNetwork.toPlayer(p, new VoiceNetwork.Role(stateFor(id)));
                    }
                }
            }
            MinecraftTweak.LOGGER.info("[twEEk] voice reading: worker is now {}", SERVER.equals(worker) ? "the server" : worker);
        }
    }

    // ---------------------------------------------------------------- サーバーのエンジン

    private static int engineState() {
        return !VoiceEngine.enabled() ? 0 : SERVER_CAND.ready ? 2 : 1;
    }

    /** エンジンの状態が変わったら、みんなに知らせ直す（LOCK の中で呼ぶ）。 */
    private static void pushEngine(MinecraftServer server) {
        int state = engineState();
        if (state == sentEngine) {
            return;
        }
        sentEngine = state;
        for (UUID id : LISTENERS) {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p != null) {
                VoiceNetwork.toPlayer(p, new VoiceNetwork.Dict(dictJson(p)));
            }
        }
    }

    /**
     * 5秒ごとに、配る相手とサーバーのエンジンを見直す。あとから VOICEVOX を起動した時や、
     * 遊んでいる途中で「サーバーのエンジン」をオンにした時も、入り直さずに使えるようにする。
     */
    private static void watch() {
        if (watching) {
            return;
        }
        watching = true;
        LATER.scheduleWithFixedDelay(() -> {
            MinecraftServer server = serverRef;
            if (server == null || !server.isRunning()) {
                return;
            }
            server.execute(() -> {
                synchronized (LOCK) {
                    if (!active()) {
                        return;
                    }
                    for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                        join(p);
                    }
                    if (LISTENERS.isEmpty()) {
                        return;
                    }
                    if (VoiceEngine.enabled() && !SERVER_CAND.ready
                            && System.currentTimeMillis() - lastServerBench >= 30_000) {
                        benchServer(true);
                    }
                    reelect(server);
                    pushEngine(server);
                }
            });
        }, 5, 5, TimeUnit.SECONDS);
    }

    private static void warnSynth(Throwable e) {
        long now = System.currentTimeMillis();
        if (now - lastSynthWarn >= 60_000) {
            lastSynthWarn = now;
            MinecraftTweak.LOGGER.warn("[twEEk] voice reading: the server could not generate or send a voice", e);
        }
    }

    /** サーバーのエンジンで試し文を作って、速さを測る（別のスレッドで。force でなければ5分に1回まで）。 */
    private static void benchServer(boolean force) {
        if (!VoiceEngine.enabled()) {
            return;
        }
        long now = System.currentTimeMillis();
        if (!force && now - lastServerBench < 5 * 60_000L) {
            return;
        }
        lastServerBench = now;
        SYNTH.submit(() -> {
            boolean ok = true;
            long ms = 0;
            try {
                long t0 = System.nanoTime();
                VoiceEngine.synthesize(TEST_TEXT, VoiceReadingFeature.INSTANCE.speaker.get());
                ms = (System.nanoTime() - t0) / 1_000_000L;
                if (engineDownLogged) {
                    engineDownLogged = false;
                    MinecraftTweak.LOGGER.info("[twEEk] voice reading: the server engine is available now");
                }
            } catch (Throwable e) {
                ok = false;
                if (!engineDownLogged) {
                    engineDownLogged = true;
                    MinecraftTweak.LOGGER.warn("[twEEk] voice reading: cannot use the server engine at {}:{} ({})",
                            VoiceReadingFeature.INSTANCE.host.get(), VoiceReadingFeature.INSTANCE.port.get(), e.toString());
                }
            }
            boolean ready = ok;
            int score = (int) Math.max(1, ms);
            MinecraftServer server = serverRef;
            if (server != null) {
                server.execute(() -> {
                    synchronized (LOCK) {
                        SERVER_CAND.ready = ready;
                        SERVER_CAND.failures = 0;
                        SERVER_CAND.score = ready ? score : Integer.MAX_VALUE;
                        reelect(server);
                        pushEngine(server);
                    }
                });
            }
        });
    }

    /** サーバーが担当のとき、送る役のプレイヤーから読む文が届いた。サーバーのエンジンで声にして、みんなに中継する。 */
    public static void onLine(ServerPlayer player, String jobId, String text, int speaker) {
        if (!active() || text == null || text.isBlank() || text.length() > 600 || speaker < 0) {
            return;
        }
        MinecraftServer server = player.getServer();
        synchronized (LOCK) {
            if (server == null || !SERVER.equals(worker) || !player.getUUID().equals(reporter)) {
                return;
            }
        }
        generate(server, jobId, text, speaker, null);
    }

    /**
     * 自分だけが読む文（自分向けのシステムメッセージや Call AI の返事など）を、サーバーのエンジンで声にして
     * その人だけに返す。自分のPCに VOICEVOX がなくても読めるようにする。
     */
    public static void onOwnLine(ServerPlayer player, String jobId, String text, int speaker) {
        if (!active() || text == null || text.isBlank() || text.length() > 600 || speaker < 0) {
            return;
        }
        MinecraftServer server = player.getServer();
        synchronized (LOCK) {
            if (server == null || !LISTENERS.contains(player.getUUID()) || engineState() != 2) {
                return;
            }
        }
        generate(server, jobId, text, speaker, player.getUUID());
    }

    /** サーバーのエンジンで声を作って送る。only が null ならみんなに、そうでなければその人だけに。 */
    private static void generate(MinecraftServer server, String jobId, String text, int speaker, UUID only) {
        if (PENDING.incrementAndGet() > 8) {
            PENDING.decrementAndGet();
            return; // たまりすぎたら飛ばす
        }
        SYNTH.submit(() -> {
            try {
                long t0 = System.nanoTime();
                byte[] wav = VoiceEngine.synthesize(text, speaker);
                long ms = (System.nanoTime() - t0) / 1_000_000L;
                VoiceAudio.Packed packed = VoiceAudio.pack(wav);
                java.util.List<byte[]> chunks = VoiceAudio.split(packed.data());
                if (chunks == null) {
                    warnSynth(new IllegalStateException("voice data is too large: " + packed.data().length + " bytes"));
                    return;
                }
                int norm = (int) Math.max(1, Math.min(600_000, ms * 20 / Math.max(5, text.length())));
                server.execute(() -> {
                    synchronized (LOCK) {
                        for (UUID id : LISTENERS) {
                            ServerPlayer p = only == null || only.equals(id) ? server.getPlayerList().getPlayer(id) : null;
                            if (p == null) {
                                continue;
                            }
                            for (int i = 0; i < chunks.size(); i++) {
                                VoiceNetwork.toPlayer(p, new VoiceNetwork.Relay(jobId, i, chunks.size(), packed.rate(), chunks.get(i)));
                            }
                        }
                        SERVER_CAND.failures = 0;
                        if (only != null) {
                            return;
                        }
                        SERVER_CAND.score = SERVER_CAND.score == Integer.MAX_VALUE ? norm : (SERVER_CAND.score + norm) / 2;
                        int slow = VoiceReadingFeature.INSTANCE.slowMs.get();
                        reelect(server);
                        if (norm > slow) {
                            LATER.schedule(() -> benchServer(true), 60, TimeUnit.SECONDS);
                        }
                    }
                });
            } catch (Throwable e) {
                warnSynth(e);
                server.execute(() -> {
                    synchronized (LOCK) {
                        if (++SERVER_CAND.failures >= 2) {
                            SERVER_CAND.ready = false;
                            SERVER_CAND.score = Integer.MAX_VALUE;
                            reelect(server);
                            pushEngine(server);
                        }
                    }
                });
            } finally {
                PENDING.decrementAndGet();
            }
        });
    }

    /** 担当から声の一部が届いた。みんな（担当以外のこのmod入りのプレイヤー）に中継する。 */
    public static void onAudio(ServerPlayer player, VoiceNetwork.Audio a) {
        if (!active()) {
            return;
        }
        MinecraftServer server = player.getServer();
        synchronized (LOCK) {
            UUID id = player.getUUID();
            if (!id.equals(worker) || server == null) {
                return;
            }
            Cand c = CANDS.get(id);
            if (a.total() <= 0) {
                if (c != null && ++c.failures >= 2) {
                    c.ready = false;
                    c.score = Integer.MAX_VALUE;
                    reelect(server);
                }
                return;
            }
            if (a.total() > MAX_CHUNKS || a.index() < 0 || a.index() >= a.total() || a.data().length > VoiceNetwork.CHUNK) {
                return;
            }
            if (a.index() == 0 && c != null) {
                c.failures = 0;
                if (a.normMs() > 0) {
                    c.score = c.score == Integer.MAX_VALUE ? a.normMs() : (c.score + a.normMs()) / 2;
                    reelect(server);
                }
            }
            VoiceNetwork.Relay relay = new VoiceNetwork.Relay(a.jobId(), a.index(), a.total(), a.rate(), a.data());
            for (UUID other : LISTENERS) {
                if (other.equals(id)) {
                    continue;
                }
                ServerPlayer p = server.getPlayerList().getPlayer(other);
                if (p != null) {
                    VoiceNetwork.toPlayer(p, relay);
                }
            }
        }
    }

    // ---------------------------------------------------------------- 辞書

    private static Path dictFile() {
        return net.neoforged.fml.loading.FMLPaths.CONFIGDIR.get().resolve(MinecraftTweak.MODID).resolve("voice_dictionary_server.txt");
    }

    private static boolean isRegex(String word) {
        return word.length() >= 3 && word.startsWith("/") && word.indexOf('/', 1) > 1;
    }

    private static void loadDict() {
        if (dictLoaded) {
            return;
        }
        dictLoaded = true;
        try {
            Path file = dictFile();
            if (!Files.exists(file)) {
                return;
            }
            for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                if (line.isBlank() || line.startsWith("#")) {
                    continue;
                }
                int eq = isRegex(line) ? line.indexOf("/=", 1) + 1 : line.indexOf('=');
                if (eq > 0 && DICT.size() < DICT_MAX) {
                    DICT.put(line.substring(0, eq), line.substring(eq + 1));
                }
            }
        } catch (Exception e) {
            MinecraftTweak.LOGGER.warn("[twEEk] could not read the server voice dictionary", e);
        }
    }

    private static void saveDict() {
        StringBuilder sb = new StringBuilder("# twEEk voice reading: server dictionary (word=reading, one per line)\n");
        for (Map.Entry<String, String> e : DICT.entrySet()) {
            sb.append(e.getKey()).append('=').append(e.getValue()).append('\n');
        }
        try {
            Path file = dictFile();
            Files.createDirectories(file.getParent());
            Files.writeString(file, sb.toString(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            MinecraftTweak.LOGGER.warn("[twEEk] could not save the server voice dictionary", e);
        }
    }

    private static String dictJson(ServerPlayer player) {
        JsonObject o = new JsonObject();
        o.addProperty("edit", isOp(player));
        o.addProperty("engine", engineState());
        JsonArray arr = new JsonArray();
        int chars = 0;
        for (Map.Entry<String, String> e : DICT.entrySet()) {
            chars += e.getKey().length() + e.getValue().length() + 10;
            if (chars > 150_000) {
                break;
            }
            JsonArray pair = new JsonArray();
            pair.add(e.getKey());
            pair.add(e.getValue());
            arr.add(pair);
        }
        o.add("dict", arr);
        return o.toString();
    }

    private static String clean(String s) {
        return s == null ? "" : s.replace("\r", "").replace("\n", " ").trim();
    }

    private static boolean put(String word, String reading) {
        word = clean(word);
        reading = clean(reading);
        if (word.isEmpty() || word.length() > WORD_MAX || reading.length() > WORD_MAX) {
            return false;
        }
        if (word.startsWith("/") && word.endsWith("/") && word.length() >= 3) {
            try {
                Pattern.compile(word.substring(1, word.length() - 1));
            } catch (RuntimeException e) {
                return false;
            }
        }
        if (!DICT.containsKey(word) && DICT.size() >= DICT_MAX) {
            return false;
        }
        DICT.put(word, reading);
        return true;
    }

    /** OP（レベル3以上）から、サーバーの辞書を変える依頼。 */
    public static void onDictEdit(ServerPlayer player, int op, String text) {
        if (!active() || !isOp(player)) {
            return;
        }
        MinecraftServer server = player.getServer();
        synchronized (LOCK) {
            loadDict();
            switch (op) {
                case 0, 2 -> {
                    for (String line : text.split("\n")) {
                        int eq = isRegex(line) ? line.indexOf("/=", 1) + 1 : line.indexOf('=');
                        if (eq > 0) {
                            put(line.substring(0, eq), line.substring(eq + 1));
                        }
                    }
                }
                case 1 -> DICT.remove(clean(text));
                default -> {
                    return;
                }
            }
            saveDict();
            if (server != null) {
                for (UUID id : LISTENERS) {
                    ServerPlayer p = server.getPlayerList().getPlayer(id);
                    if (p != null) {
                        VoiceNetwork.toPlayer(p, new VoiceNetwork.Dict(dictJson(p)));
                    }
                }
            }
        }
    }
}
