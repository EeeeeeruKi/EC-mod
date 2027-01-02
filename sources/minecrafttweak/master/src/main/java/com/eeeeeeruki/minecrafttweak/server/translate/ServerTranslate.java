//#file-if TEXTRA
package com.eeeeeeruki.minecrafttweak.server.translate;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;
import com.eeeeeeruki.minecrafttweak.feature.world.ServerTranslateFeature;
import com.eeeeeeruki.minecrafttweak.network.TranslationNetwork;
import com.eeeeeeruki.minecrafttweak.textra.TextraClient;
import com.eeeeeeruki.minecrafttweak.textra.TextraJob;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import com.eeeeeeruki.minecrafttweak.platform.ModConfigSpec;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import java.util.zip.GZIPOutputStream;

/**
 * サーバーでの自動翻訳。日本語がないmodの en_us.json を TexTra で訳して、クライアントに送る。
 * 作ったものは minecrafttweak-textra-server に残す（同じ文は2回送らない）。
 */
public final class ServerTranslate {
    private static final int PACKET_CHARS = 150_000;
    /** これまでに訳せた分（サーバーのスレッドだけで触る）。 */
    private static final Map<String, Map<String, String>> DONE = new LinkedHashMap<>();
    private static volatile int generation;
    private static volatile boolean running;
    private static boolean on;
    private static String startedWith;
    private static int ticks;

    private ServerTranslate() {
    }

    public static void init() {
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> tick(e.getServer()));
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> {
            if (on && e.getEntity() instanceof ServerPlayer player) {
                send(List.of(player), DONE);
            }
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent e) -> {
            generation++;
            on = false;
            startedWith = null;
            DONE.clear();
        });
    }

    private static void tick(MinecraftServer server) {
        if (++ticks % 20 != 0) {
            return;
        }
        ServerTranslateFeature feature = ServerTranslateFeature.INSTANCE;
        if (!feature.isEnabled()) {
            if (on) {
                on = false;
                generation++;
                startedWith = null;
                DONE.clear();
                for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                    TranslationNetwork.send(p, false, new byte[0]);
                }
            }
            return;
        }
        if (!on) {
            on = true;
            send(server.getPlayerList().getPlayers(), DONE);
        }
        String userId = open(feature.userId);
        String key = open(feature.apiKey);
        String secret = open(feature.apiSecret);
        String signature = userId + "\n" + key + "\n" + secret;
        if (running || signature.equals(startedWith)) {
            return;
        }
        startedWith = signature;
        if (userId.isEmpty() || key.isEmpty() || secret.isEmpty()) {
            MinecraftTweak.LOGGER.warn("minEcraft twEEk: server translation needs the TexTra user ID, API key and API secret in config/minecrafttweak.toml");
            return;
        }
        int started = generation;
        int limit = feature.perLaunch.get();
        running = true;
        MinecraftTweak.LOGGER.info("minEcraft twEEk: server translation started. English text is sent to NICT TexTra (Powered by NICT).");
        Thread thread = new Thread(() -> {
            try {
                Path root = FMLPaths.GAMEDIR.get().resolve("minecrafttweak-textra-server");
                TextraJob.Result result = TextraJob.run(new TextraClient(TextraClient.BASE, userId, key, secret),
                        collect(), root, limit, () -> generation == started,
                        changed -> server.execute(() -> {
                            if (generation == started && !changed.isEmpty()) {
                                changed.forEach((ns, map) -> DONE.put(ns, map));
                                send(server.getPlayerList().getPlayers(), changed);
                            }
                        }));
                MinecraftTweak.LOGGER.info("minEcraft twEEk: server translation finished ({} lines sent)", result.sentLines());
            } catch (RuntimeException e) {
                MinecraftTweak.LOGGER.warn("minEcraft twEEk: server translation failed: {}", e.toString());
            } finally {
                running = false;
            }
        }, "minEcraft twEEk server TexTra");
        thread.setDaemon(true);
        thread.start();
    }

    /** 設定の値を戻す。暗号化していなければ、暗号化して書き直す。 */
    private static String open(ModConfigSpec.ConfigValue<String> value) {
        String raw = value.get().trim();
        if (!raw.isEmpty() && !raw.startsWith(SecretBox.PREFIX)) {
            String sealed = SecretBox.encrypt(raw);
            if (sealed != null) {
                value.set(sealed);
                value.save();
            }
            return raw;
        }
        return SecretBox.decrypt(raw);
    }

    /** 入っているmodのうち、日本語がどこにもない名前空間の en_us。 */
    private static Map<String, Map<String, String>> collect() {
        Set<String> japanese = new HashSet<>(List.of("minecraft", "realms"));
        Map<String, Map<String, String>> english = new LinkedHashMap<>();
        ModList.get().getModFiles().forEach(info -> {
            Path assets = info.getFile().findResource("assets");
            if (!Files.isDirectory(assets)) {
                return;
            }
            try (Stream<Path> dirs = Files.list(assets)) {
                dirs.forEach(dir -> {
                    String namespace = dir.getFileName().toString().replace("/", "");
                    if (Files.isRegularFile(dir.resolve("lang").resolve("ja_jp.json"))) {
                        japanese.add(namespace);
                    }
                    Path en = dir.resolve("lang").resolve("en_us.json");
                    if (!Files.isRegularFile(en)) {
                        return;
                    }
                    try (Reader reader = Files.newBufferedReader(en, StandardCharsets.UTF_8)) {
                        for (Map.Entry<String, JsonElement> e : JsonParser.parseReader(reader).getAsJsonObject().entrySet()) {
                            if (e.getValue().isJsonPrimitive()) {
                                english.computeIfAbsent(namespace, n -> new LinkedHashMap<>())
                                        .put(e.getKey(), e.getValue().getAsString());
                            }
                        }
                    } catch (IOException | RuntimeException e) {
                        MinecraftTweak.LOGGER.warn("minEcraft twEEk: could not read {}: {}", en, e.toString());
                    }
                });
            } catch (IOException e) {
                MinecraftTweak.LOGGER.warn("minEcraft twEEk: could not list the assets of a mod: {}", e.toString());
            }
        });
        english.keySet().removeAll(japanese);
        return english;
    }

    /** 大きくなりすぎないように、分けて送る。 */
    private static void send(List<ServerPlayer> players, Map<String, Map<String, String>> data) {
        Map<String, Map<String, String>> part = new LinkedHashMap<>();
        int chars = 0;
        for (Map.Entry<String, Map<String, String>> ns : data.entrySet()) {
            for (Map.Entry<String, String> e : ns.getValue().entrySet()) {
                part.computeIfAbsent(ns.getKey(), n -> new LinkedHashMap<>()).put(e.getKey(), e.getValue());
                chars += e.getKey().length() + e.getValue().length();
                if (chars >= PACKET_CHARS) {
                    flush(players, part);
                    part.clear();
                    chars = 0;
                }
            }
        }
        flush(players, part); // 空でも「サーバーが翻訳している」ことが伝わる
    }

    private static void flush(List<ServerPlayer> players, Map<String, Map<String, String>> part) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (GZIPOutputStream out = new GZIPOutputStream(bytes)) {
            out.write(new Gson().toJson(part).getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            return;
        }
        byte[] data = bytes.toByteArray();
        for (ServerPlayer player : players) {
            TranslationNetwork.send(player, true, data);
        }
    }
}
