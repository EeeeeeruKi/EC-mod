package com.eeeeeeruki.minecrafttweak.server;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;
import com.eeeeeeruki.minecrafttweak.feature.client.DiceBotFeature;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import com.eeeeeeruki.minecrafttweak.legacy.Component;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.text.TextFormatting;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * BCDice（ダイスボット）。サーバーで動く。
 *
 * - チャットの最初の言葉が、設定したゲームシステムのダイスのコマンドなら、BCDice-API に振ってもらい、結果をそのまま全員に流す。
 *   どの言葉がコマンドかは、BCDice-API が教えてくれる正規表現（command_pattern）で決める。
 * - 「rccb」はこのmodだけのコマンド。1D100 で成功値を決めてから、その成功値で CCB（5%ルール）の判定をする。
 * - 「S」から始まるシークレットダイスは、結果を振った人にだけ見せる。
 */
public final class DiceBot {
    /** command_pattern をもらえるまで使う、BCDice の共通コマンドの頭。 */
    private static final Pattern FALLBACK = Pattern.compile(
            "^S?([+\\-(]*\\d+|\\d+B\\d+|\\d+R\\d+|\\d+U\\d+|C[+\\-(]*\\d+|CHOICE|D66|(REPEAT|REP|X)\\d+|CCB|CC|RESB|RES|CBRB|CBR)",
            Pattern.CASE_INSENSITIVE);
    private static final Random RANDOM = new Random();
    private static final ExecutorService POOL = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "minEcraft twEEk BCDice");
        t.setDaemon(true);
        return t;
    });
    private static volatile Pattern pattern;
    private static volatile String patternKey = "";
    private static volatile boolean loadingPattern;

    private DiceBot() {
    }

    private static boolean enabled() {
        return DiceBotFeature.INSTANCE != null && DiceBotFeature.INSTANCE.isEnabled();
    }

    private static String system() {
        try {
            String s = DiceBotFeature.INSTANCE.gameSystem.get().trim();
            return s.isEmpty() ? "DiceBot" : s;
        } catch (Exception e) {
            return "Cthulhu";
        }
    }

    private static String api() {
        try {
            String s = DiceBotFeature.INSTANCE.apiUrl.get().trim();
            while (s.endsWith("/")) {
                s = s.substring(0, s.length() - 1);
            }
            return s;
        } catch (Exception e) {
            return "https://bcdice.onlinesession.app";
        }
    }

    /** 人ごとの、次にダイスを振れる時刻（公開の BCDice-API に続けて送りすぎないように）。 */
    private static final java.util.Map<java.util.UUID, Long> NEXT = new java.util.HashMap<>();

    /** 振ってよければ true。振った回数が多いほど、次まで長く待つ（1回で1秒、10回で約4秒）。 */
    private static boolean allow(java.util.UUID id, int times) {
        long now = System.currentTimeMillis();
        Long next = NEXT.get(id);
        if (next != null && now < next) {
            return false;
        }
        if (NEXT.size() > 256) {
            NEXT.values().removeIf(t -> t < now); // メモリの方針: ずっとためこまない
        }
        NEXT.put(id, now + 1000L + 300L * (times - 1));
        return true;
    }

    /** ふつうの会話（「3人いる」など）ではなく、ダイスのつもりで書いた文か。待つように知らせるのはこのときだけ。 */
    private static final Pattern DICE_LIKE = Pattern.compile("\\d[dbru]\\d*|^s?(cc|res|cbr|choice|d66|rccb)", Pattern.CASE_INSENSITIVE);

    private static void tooFast(EntityPlayerMP player, String command) {
        if (DICE_LIKE.matcher(command).find()) {
            com.eeeeeeruki.minecrafttweak.compat.Texts.sendSystem(player, prefix().append(com.eeeeeeruki.minecrafttweak.compat.Texts.translatableWithFallback(
                    "minecrafttweak.dicebot.wait", "少し待ってから振ってください。")).withStyle(TextFormatting.RED));
        }
    }

    /** チャットが送られたとき（サーバーのメインスレッド）。 */
    public static void onChat(EntityPlayerMP player, String message) {
        if (!enabled() || message == null) {
            return;
        }
        String text = message.strip();
        if (text.isEmpty()) {
            return;
        }
        String command = text.split("\\s+", 2)[0];
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        if (command.equalsIgnoreCase("rccb")) {
            if (!allow(player.getUniqueID(), 1)) {
                tooFast(player, command);
                return;
            }
            String result = rccb();
            long sentAt = System.currentTimeMillis();
            POOL.submit(() -> afterChat(server, sentAt, () -> broadcast(server, player, Component.literal(result))));
            return;
        }
        if (!currentPattern().matcher(command).find()) {
            return;
        }
        if (!allow(player.getUniqueID(), 1)) {
            tooFast(player, command);
            return;
        }
        String system = system();
        String api = api();
        long sentAt = System.currentTimeMillis();
        POOL.submit(() -> {
            try {
                JsonObject result = roll(api, system, command);
                if (result == null || !result.has("ok") || !result.get("ok").getAsBoolean() || !result.has("text")) {
                    return; // コマンドではなかった
                }
                String out = result.get("text").getAsString();
                boolean secret = result.has("secret") && result.get("secret").getAsBoolean();
                afterChat(server, sentAt, () -> {
                    if (secret) {
                        com.eeeeeeruki.minecrafttweak.compat.Texts.sendSystem(player, prefix().append(com.eeeeeeruki.minecrafttweak.compat.Texts.translatableWithFallback(
                                "minecrafttweak.dicebot.secret_self", "(シークレット) %s", out)));
                        broadcast(server, null, com.eeeeeeruki.minecrafttweak.compat.Texts.translatableWithFallback("minecrafttweak.dicebot.secret_others",
                                "%s がシークレットダイスを振りました", Component.of(player.getDisplayName())));
                    } else {
                        broadcast(server, player, Component.literal(out));
                    }
                });
            } catch (Exception e) {
                MinecraftTweak.LOGGER.debug("minEcraft twEEk: BCDice request failed", e);
                server.addScheduledTask(() -> com.eeeeeeruki.minecrafttweak.compat.Texts.sendSystem(player, prefix().append(com.eeeeeeruki.minecrafttweak.compat.Texts.translatableWithFallback(
                        "minecrafttweak.dicebot.error", "BCDice につながりませんでした（%s）", String.valueOf(e.getMessage())))
                        .withStyle(TextFormatting.RED)));
            }
        });
    }

    /** 結果を出すまでに空ける時間（チャットの文がみんなの画面に出てから結果を出すため）。 */
    private static final long DELAY_MS = 300;

    /**
     * チャットの文が流れたあとに結果を出す。チャットを受け取ってから DELAY_MS たつまで待ってから、
     * サーバーのメインスレッドの次の処理の順番に回す（別のスレッドから呼ぶ）。
     */
    private static void afterChat(MinecraftServer server, long sentAt, Runnable task) {
        long wait = sentAt + DELAY_MS - System.currentTimeMillis();
        if (wait > 0) {
            try {
                Thread.sleep(wait);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        server.addScheduledTask(task);
    }

    /** rccb: 成功値を 1D100 で決めて、その値で CCB（クリティカル 5 以下・ファンブル 96 以上）の判定をする。 */
    static String rccb() {
        int target = RANDOM.nextInt(100) + 1;
        int roll = RANDOM.nextInt(100) + 1;
        String judge;
        if (roll <= target) {
            judge = roll <= 5 ? "クリティカル！" : "成功";
        } else {
            judge = roll >= 96 ? "ファンブル！" : "失敗";
        }
        return "成功値決定ロール: " + target + ", 判定ロール: " + roll + " (" + judge + ")";
    }

    private static Component prefix() {
        return Component.literal("[BCDice] ").withStyle(TextFormatting.GOLD);
    }

    private static void broadcast(MinecraftServer server, EntityPlayerMP player, Component body) {
        Component line = prefix();
        if (player != null) {
            line.append(Component.of(player.getDisplayName())).append(": ");
        }
        line.append(body);
        server.getPlayerList().sendMessage(line.toVanilla());
    }

    private static JsonObject get(String url) throws Exception {
        // 1.12.2（Java 8）には java.net.http がないので、HttpURLConnection を使う
        java.net.HttpURLConnection conn = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
        conn.setConnectTimeout(8000);
        conn.setReadTimeout(10000);
        conn.setInstanceFollowRedirects(true);
        conn.setRequestProperty("User-Agent", "minEcraft-twEEk (Minecraft mod; https://github.com/EeeeeeruKi/EC-mod)");
        try {
            int status = conn.getResponseCode();
            if (status >= 500) {
                throw new IllegalStateException("HTTP " + status);
            }
            java.io.InputStream in = status >= 400 ? conn.getErrorStream() : conn.getInputStream();
            String body;
            try (java.io.InputStream stream = in) {
                body = stream == null ? "" : new String(com.google.common.io.ByteStreams.toByteArray(stream), StandardCharsets.UTF_8);
            }
            try {
                return new com.google.gson.JsonParser().parse(body).getAsJsonObject();
            } catch (Exception e) {
                if (status != 200) {
                    throw new IllegalStateException("HTTP " + status);
                }
                throw e;
            }
        } finally {
            conn.disconnect();
        }
    }

    private static JsonObject roll(String api, String system, String command) throws Exception {
        String url = api + "/v2/game_system/" + URLEncoder.encode(system, "UTF-8")
                + "/roll?command=" + URLEncoder.encode(command, "UTF-8");
        return get(url);
    }

    /** そのゲームシステムのコマンドの正規表現。まだなら共通のものを使いながら、裏でもらいに行く。 */
    private static Pattern currentPattern() {
        String key = api() + "|" + system();
        if (!key.equals(patternKey)) {
            pattern = null;
            patternKey = key;
        }
        Pattern p = pattern;
        if (p != null) {
            return p;
        }
        if (!loadingPattern) {
            loadingPattern = true;
            String api = api();
            String system = system();
            POOL.submit(() -> {
                try {
                    JsonObject info = get(api + "/v2/game_system/" + URLEncoder.encode(system, "UTF-8"));
                    if (info != null && info.has("command_pattern")) {
                        pattern = Pattern.compile(info.get("command_pattern").getAsString().replace("\\A", "^").replace("\\z", "$"),
                                Pattern.CASE_INSENSITIVE);
                    }
                } catch (PatternSyntaxException e) {
                    MinecraftTweak.LOGGER.warn("minEcraft twEEk: could not read the BCDice command pattern for {}", system);
                } catch (Exception e) {
                    MinecraftTweak.LOGGER.debug("minEcraft twEEk: could not load the BCDice command pattern", e);
                } finally {
                    loadingPattern = false;
                }
            });
        }
        return FALLBACK;
    }

    /** 設定コードなどでゲームシステムを変えたとき用（次のチャットで取り直す）。 */
    public static void reset() {
        pattern = null;
        patternKey = "";
    }
}
