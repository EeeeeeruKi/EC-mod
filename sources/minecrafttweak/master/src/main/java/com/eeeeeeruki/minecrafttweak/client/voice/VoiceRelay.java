//#file-if VOICE
package com.eeeeeeruki.minecrafttweak.client.voice;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;
import com.eeeeeeruki.minecrafttweak.feature.client.VoiceReadingFeature;
import com.eeeeeeruki.minecrafttweak.network.VoiceAudio;
import com.eeeeeeruki.minecrafttweak.network.VoiceNetwork;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

/**
 * サーバー経由の読み上げ（クライアント側）。
 * - サーバーにこのmodの読み上げがあると、辞書（Dict）が届く。そのときエンジンで声を作れるか試して、速さをサーバーに知らせる。
 * - 担当（Role が 1）のときは、みんなに見えるチャットを自分のエンジンで声にして、サーバーに送る。
 * - 担当でない人は、サーバーから届いた声（Relay）を順に再生する。担当がいないときは、今までどおり自分で作る。
 */
public final class VoiceRelay {
    private VoiceRelay() {
    }

    private static final String TEST_TEXT = "テストです。これは速さを測るための文です。";
    private static final int TEST_CHARS = 20;

    private static volatile boolean active;
    private static volatile int role;
    private static volatile boolean canEditDict;
    private static volatile boolean wasWorker;
    private static volatile boolean benching;
    private static volatile long lastBench;
    /** サーバーのエンジン（0: 使わない、1: つながらない、2: 使える）。 */
    private static volatile int serverEngine;
    /** 自分のPCのエンジンで声を作れると確かめられたか。 */
    private static volatile boolean localReady;

    private static final class Assembly {
        final byte[][] parts;
        final int rate;
        int count;
        final long created = System.currentTimeMillis();

        Assembly(int total, int rate) {
            this.parts = new byte[total][];
            this.rate = rate;
        }
    }

    private static final Map<String, Assembly> INCOMING = new ConcurrentHashMap<>();

    /** このサーバーが読み上げの中継をしているか。 */
    public static boolean active() {
        return active;
    }

    /** 0: 担当はいない、1: 自分が担当、2: ほかの人が担当、3: サーバーが担当（自分が文をサーバーに送る役）、4: サーバーが担当（送る役はほかの人）。 */
    public static int role() {
        return active ? role : 0;
    }

    /** サーバーが読み上げソフトを使う設定で、自分のPCのソフトは使えない。 */
    static boolean dependsOnServer() {
        return active && serverEngine > 0 && !localReady && !VoiceReader.localOnly();
    }

    /** 自分だけが読む文も、サーバーに声を作ってもらうか。 */
    static boolean serverSpeaksForMe() {
        return active && serverEngine == 2 && (role >= 3 || !localReady) && !VoiceReader.localOnly();
    }

    public static boolean canEditDict() {
        return active && canEditDict;
    }

    public static void reset() {
        active = false;
        role = 0;
        canEditDict = false;
        wasWorker = false;
        serverEngine = 0;
        localReady = false;
        INCOMING.clear();
        VoiceDictionary.clearServer();
    }

    // ---------------------------------------------------------------- 届いたもの

    public static void onDict(String json) {
        try {
            JsonObject o = JsonParser.parseString(json).getAsJsonObject();
            canEditDict = o.has("edit") && o.get("edit").getAsBoolean();
            serverEngine = o.has("engine") ? o.get("engine").getAsInt() : 0;
            List<String[]> pairs = new ArrayList<>();
            if (o.has("dict")) {
                for (JsonElement e : o.getAsJsonArray("dict")) {
                    JsonArray a = e.getAsJsonArray();
                    pairs.add(new String[]{a.get(0).getAsString(), a.get(1).getAsString()});
                }
            }
            VoiceDictionary.setServer(pairs);
        } catch (RuntimeException e) {
            MinecraftTweak.LOGGER.debug("minEcraft twEEk: bad voice dictionary from the server", e);
            return;
        }
        boolean first = !active;
        active = true;
        if (first) {
            startBench();
            watchEngine();
        }
    }

    public static void onRole(int state) {
        boolean was = wasWorker;
        role = state;
        wasWorker = state == 1;
        if (was && state == 0) {
            localReady = false; // 担当できる人がいなくなった。watchEngine() がもう一度確かめる
        }
        if (was && (state == 2 || state == 4)) {
            // 交代された。しばらくしてから、もう一度速さを測って知らせる（直っていれば、また担当になれる）
            Thread t = new Thread(() -> {
                try {
                    Thread.sleep(60_000);
                } catch (InterruptedException e) {
                    return;
                }
                startBench();
            }, "minEcraft twEEk voice rebench");
            t.setDaemon(true);
            t.start();
        }
    }

    private static Thread engineWatch;

    /** 入ったあとに読み上げソフトを起動した人も担当になれるように、使えないあいだは30秒ごとに確かめ直す。 */
    private static synchronized void watchEngine() {
        if (engineWatch != null && engineWatch.isAlive()) {
            return;
        }
        engineWatch = new Thread(() -> {
            while (active) {
                try {
                    Thread.sleep(30_000);
                } catch (InterruptedException e) {
                    return;
                }
                if (active && !localReady && VoiceReadingFeature.on()) {
                    startBench();
                }
            }
        }, "minEcraft twEEk voice engine watch");
        engineWatch.setDaemon(true);
        engineWatch.start();
    }

    public static void onRelay(String jobId, int index, int total, int rate, byte[] data) {
        if (!VoiceReadingFeature.on() || total <= 0 || total > 200 || index < 0 || index >= total) {
            return;
        }
        long now = System.currentTimeMillis();
        INCOMING.entrySet().removeIf(e -> now - e.getValue().created > 60_000);
        Assembly a = INCOMING.computeIfAbsent(jobId, k -> new Assembly(total, rate));
        synchronized (a) {
            if (a.parts.length != total || a.parts[index] != null) {
                return;
            }
            a.parts[index] = data;
            a.count++;
            if (a.count < total) {
                return;
            }
        }
        INCOMING.remove(jobId);
        try {
            ByteArrayOutputStream all = new ByteArrayOutputStream();
            for (byte[] part : a.parts) {
                all.write(part);
            }
            byte[] raw = inflate(all.toByteArray());
            byte[] wav = a.rate > 0 ? wav(raw, a.rate) : raw;
            VoiceReader.enqueueRelayed(wav);
        } catch (Exception e) {
            MinecraftTweak.LOGGER.warn("minEcraft twEEk: could not read relayed voice", e);
        }
    }

    // ---------------------------------------------------------------- 速さを測る

    /** エンジンで声を作れるか試して、速さ（20文字の試し文でかかったミリ秒）をサーバーに知らせる。 */
    public static void startBench() {
        long now = System.currentTimeMillis();
        if (benching || now - lastBench < 20_000) {
            return;
        }
        benching = true;
        lastBench = now;
        Thread t = new Thread(() -> {
            try {
                if (VoiceReader.usesWebApi() || VoiceReader.localOnly()) {
                    localReady = false;
                    sendStatus(false, 0); // ウェブのAPIで作る人と、棒読みちゃん・Open JTalk の人は担当にしない
                    return;
                }
                long ms = VoiceReader.benchmark(TEST_TEXT);
                localReady = true;
                sendStatus(true, (int) Math.max(1, ms));
            } catch (Exception e) {
                localReady = false;
                sendStatus(false, 0);
            } finally {
                benching = false;
            }
        }, "minEcraft twEEk voice bench");
        t.setDaemon(true);
        t.start();
    }

    private static void sendStatus(boolean ready, int ms) {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            if (mc.getConnection() != null && active) {
                VoiceNetwork.toServer(new VoiceNetwork.Status(ready, ms));
            }
        });
    }

    /** 自分が担当なら、声を作れなくなったことを知らせて交代してもらう。 */
    static void resign() {
        if (role() == 1) {
            localReady = false;
            sendStatus(false, 0);
        }
    }

    /** 声を作ったあと: 20文字あたりに直した所要時間。 */
    public static int normalized(long genMs, int chars) {
        return (int) Math.max(1, Math.min(600_000, genMs * TEST_CHARS / Math.max(5, chars)));
    }

    // ---------------------------------------------------------------- サーバーに送る

    /** 作った声を小さくして（16bit・モノラル・16kHz・圧縮）、サーバーに送る。 */
    public static void upload(String jobId, byte[] wav, int normMs) {
        List<VoiceNetwork.Audio> parts = new ArrayList<>();
        try {
            VoiceAudio.Packed packed = VoiceAudio.pack(wav);
            List<byte[]> chunks = VoiceAudio.split(packed.data());
            if (chunks == null) {
                uploadFail(jobId);
                return;
            }
            for (int i = 0; i < chunks.size(); i++) {
                parts.add(new VoiceNetwork.Audio(jobId, i, chunks.size(), packed.rate(), normMs, chunks.get(i)));
            }
        } catch (Exception e) {
            uploadFail(jobId);
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            if (mc.getConnection() != null) {
                for (VoiceNetwork.Audio p : parts) {
                    VoiceNetwork.toServer(p);
                }
            }
        });
    }

    /** サーバーが声を作る担当のとき: 読む文をサーバーに送る（声はサーバーが作って、みんなに中継する）。 */
    public static void sendLine(String jobId, String text, int speaker) {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            if (mc.getConnection() != null) {
                VoiceNetwork.toServer(new VoiceNetwork.Line(jobId, text, speaker));
            }
        });
    }

    /** 自分だけが読む文をサーバーに送る（声はサーバーが作って、自分にだけ届く）。 */
    static void sendOwnLine(String text, int speaker) {
        String jobId = newJobId();
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            if (mc.getConnection() != null && active) {
                VoiceNetwork.toServer(new VoiceNetwork.OwnLine(jobId, text, speaker));
            }
        });
    }

    public static void uploadFail(String jobId) {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            if (mc.getConnection() != null) {
                VoiceNetwork.toServer(new VoiceNetwork.Audio(jobId, 0, 0, 0, 0, new byte[0]));
            }
        });
    }

    public static String newJobId() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 16);
    }

    // ---------------------------------------------------------------- サーバーの辞書を変える

    public static void sendDictEdit(int op, String text) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getConnection() != null && canEditDict()) {
            VoiceNetwork.toServer(new VoiceNetwork.DictEdit(op, text));
        }
    }

    /** 「語=読み」をまとめて送る（1回 9000 文字までなので、分けて送る）。 */
    public static void sendDictBulk(Map<String, String> entries) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> e : entries.entrySet()) {
            String line = e.getKey().replace("\n", " ") + "=" + e.getValue().replace("\n", " ") + "\n";
            if (sb.length() + line.length() > 2800) {
                sendDictEdit(2, sb.toString());
                sb.setLength(0);
            }
            sb.append(line);
        }
        if (sb.length() > 0) {
            sendDictEdit(2, sb.toString());
        }
    }

    // ---------------------------------------------------------------- 形の変換

    private static byte[] deflate(byte[] in) throws java.io.IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(in.length / 2 + 16);
        try (DeflaterOutputStream d = new DeflaterOutputStream(out, new Deflater(6))) {
            d.write(in);
        }
        return out.toByteArray();
    }

    private static byte[] inflate(byte[] in) throws java.io.IOException {
        try (InflaterInputStream i = new InflaterInputStream(new ByteArrayInputStream(in))) {
            ByteArrayOutputStream out = new ByteArrayOutputStream(in.length * 3);
            byte[] buf = new byte[8192];
            int n;
            while ((n = i.read(buf)) > 0) {
                out.write(buf, 0, n);
                if (out.size() > 16 * 1024 * 1024) {
                    throw new java.io.IOException("too big");
                }
            }
            return out.toByteArray();
        }
    }

    private static byte[] wav(byte[] pcm, int rate) {
        ByteBuffer b = ByteBuffer.allocate(44 + pcm.length).order(ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes(StandardCharsets.US_ASCII)).putInt(36 + pcm.length);
        b.put("WAVE".getBytes(StandardCharsets.US_ASCII));
        b.put("fmt ".getBytes(StandardCharsets.US_ASCII)).putInt(16).putShort((short) 1).putShort((short) 1)
                .putInt(rate).putInt(rate * 2).putShort((short) 2).putShort((short) 16);
        b.put("data".getBytes(StandardCharsets.US_ASCII)).putInt(pcm.length);
        b.put(pcm);
        return b.array();
    }
}
