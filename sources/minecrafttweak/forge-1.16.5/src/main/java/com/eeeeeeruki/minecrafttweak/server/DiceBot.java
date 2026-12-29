package com.eeeeeeruki.minecrafttweak.server;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;
import com.eeeeeeruki.minecrafttweak.feature.client.DiceBotFeature;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerPlayer;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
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
    private static final ExecutorService POOL = com.eeeeeeruki.minecrafttweak.core.Workers.pool("minEcraft twEEk BCDice", 1);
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

    /** 繰り返し「x5 1d20」の「x5」 */
    private static final Pattern REPEAT = Pattern.compile("^[xX](\\d{1,4})$");
    /** チャットに出す回数の上限（それより後は振った人にささやく） */
    private static final int RCCB_PUBLIC = 10, ROLL_PUBLIC = 10;
    /** 繰り返しの回数の上限（1回ごとに BCDice-API へ送るので、少なくする） */
    private static final int MAX_REPEAT = 10;
    /** 1行に並べる回数（rccb 以外） */
    private static final int PER_LINE = 3;
    /** 投げて見せる rccb の回数（100面ダイスは大きいので） */
    private static final int RCCB_THROWN = 4;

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

    private static void tooFast(ServerPlayer player, String command) {
        if (DICE_LIKE.matcher(command).find()) {
            com.eeeeeeruki.minecrafttweak.compat.Texts.sendSystem(player, prefix().append(com.eeeeeeruki.minecrafttweak.compat.Texts.translatableWithFallback("minecrafttweak.dicebot.wait",
                    "少し待ってから振ってください。")).withStyle(ChatFormatting.RED));
        }
    }

    /** チャットが送られたとき（サーバーのメインスレッド）。 */
    public static void onChat(ServerPlayer player, String message) {
        if (!enabled() || message == null) {
            return;
        }
        String text = message.strip();
        if (text.isEmpty()) {
            return;
        }
        String[] words = text.split("\\s+", 3);
        String command = words[0];
        int times = 1;
        java.util.regex.Matcher rep = REPEAT.matcher(command);
        if (rep.matches() && words.length >= 2) {
            times = Integer.parseInt(rep.group(1));
            if (times < 1) {
                return;
            }
            times = Math.min(times, MAX_REPEAT);
            command = words[1];
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        if (command.equalsIgnoreCase("rccb")) {
            if (!allow(player.getUUID(), times)) {
                tooFast(player, command);
                return;
            }
            int n = times;
            java.util.List<String> results = new java.util.ArrayList<>();
            java.util.List<int[]> dice = new java.util.ArrayList<>();
            for (int k = 0; k < n; k++) {
                int[] rolls = new int[2];
                results.add(rccb(rolls));
                if (k < Math.min(RCCB_THROWN, RCCB_PUBLIC)) {
                    // 100面ダイスを2つ（成功値と判定）、1ブロックくらいの大きさで投げる
                    dice.add(new int[]{100, rolls[0], DiceThrow.D100});
                    dice.add(new int[]{100, rolls[1], DiceThrow.D100});
                }
            }
            long sentAt = System.currentTimeMillis();
            POOL.submit(() -> afterChat(server, sentAt, () -> {
                if (n == 1) {
                    broadcast(server, player, new net.minecraft.network.chat.TextComponent(results.get(0)));
                } else {
                    for (int k = 0; k < n; k++) {
                        Component line = new net.minecraft.network.chat.TextComponent(numbered(k) + results.get(k));
                        if (k < RCCB_PUBLIC) {
                            broadcast(server, player, line);
                        } else {
                            whisper(player, line);
                        }
                    }
                }
                DiceThrow.send(server, player, dice, 1.0f, DiceThrow.SOUND_MANY);
            }));
            return;
        }
        if (!currentPattern().matcher(command).find()) {
            return;
        }
        if (!allow(player.getUUID(), times)) {
            tooFast(player, command);
            return;
        }
        String system = system();
        String api = api();
        String cmd = command;
        int n = times;
        long sentAt = System.currentTimeMillis();
        POOL.submit(() -> {
            try {
                java.util.List<JsonObject> results = rollMany(api, system, cmd, n);
                JsonObject first = results.get(0);
                if (!ok(first)) {
                    return; // コマンドではなかった
                }
                boolean secret = false;
                java.util.List<String> texts = new java.util.ArrayList<>();
                for (JsonObject r : results) {
                    if (!ok(r)) {
                        texts.add("?");
                        continue;
                    }
                    secret |= r.has("secret") && r.get("secret").getAsBoolean();
                    texts.add(r.get("text").getAsString());
                }
                boolean isSecret = secret;
                afterChat(server, sentAt, () -> {
                    if (n == 1) {
                        String out = texts.get(0);
                        if (isSecret) {
                            com.eeeeeeruki.minecrafttweak.compat.Texts.sendSystem(player, prefix().append(com.eeeeeeruki.minecrafttweak.compat.Texts.translatableWithFallback(
                                    "minecrafttweak.dicebot.secret_self", "(シークレット) %s", out)));
                            broadcast(server, null, com.eeeeeeruki.minecrafttweak.compat.Texts.translatableWithFallback("minecrafttweak.dicebot.secret_others",
                                    "%s がシークレットダイスを振りました", player.getDisplayName()));
                        } else {
                            broadcast(server, player, new net.minecraft.network.chat.TextComponent(out));
                            int count = randCount(first);
                            DiceThrow.send(server, player, DiceThrow.fromRands(first), 0.75f,
                                    count <= 1 ? DiceThrow.SOUND_ONE : DiceThrow.SOUND_MANY);
                        }
                        return;
                    }
                    // 繰り返し: 1行に3回ずつ。上限より後は振った人にささやく
                    for (int start = 0; start < n; start += PER_LINE) {
                        boolean pub = !isSecret && start < ROLL_PUBLIC;
                        int end = Math.min(n, start + PER_LINE);
                        if (pub) {
                            end = Math.min(end, ROLL_PUBLIC);
                        }
                        StringBuilder sb = new StringBuilder();
                        for (int k = start; k < end; k++) {
                            if (k > start) {
                                sb.append("   ");
                            }
                            sb.append(numbered(k)).append(shortResult(texts.get(k)));
                        }
                        if (pub) {
                            broadcast(server, player, new net.minecraft.network.chat.TextComponent(sb.toString()));
                        } else if (isSecret) {
                            com.eeeeeeruki.minecrafttweak.compat.Texts.sendSystem(player, prefix().append(com.eeeeeeruki.minecrafttweak.compat.Texts.translatableWithFallback(
                                    "minecrafttweak.dicebot.secret_self", "(シークレット) %s", sb.toString())));
                        } else {
                            whisper(player, new net.minecraft.network.chat.TextComponent(sb.toString()));
                        }
                        start = end - PER_LINE;
                    }
                    if (isSecret) {
                        broadcast(server, null, com.eeeeeeruki.minecrafttweak.compat.Texts.translatableWithFallback("minecrafttweak.dicebot.secret_others",
                                "%s がシークレットダイスを振りました", player.getDisplayName()));
                        return;
                    }
                    java.util.List<int[]> dice = new java.util.ArrayList<>();
                    for (int k = 0; k < Math.min(n, ROLL_PUBLIC); k++) {
                        dice.addAll(DiceThrow.fromRands(results.get(k)));
                    }
                    DiceThrow.send(server, player, dice, 0.75f, DiceThrow.SOUND_MANY);
                });
            } catch (Exception e) {
                MinecraftTweak.LOGGER.debug("minEcraft twEEk: BCDice request failed", e);
                server.execute(() -> com.eeeeeeruki.minecrafttweak.compat.Texts.sendSystem(player, prefix().append(com.eeeeeeruki.minecrafttweak.compat.Texts.translatableWithFallback(
                        "minecrafttweak.dicebot.error", "BCDice につながりませんでした（%s）", String.valueOf(e.getMessage())))
                        .withStyle(ChatFormatting.RED)));
            }
        });
    }

    private static boolean ok(JsonObject result) {
        return result != null && result.has("ok") && result.get("ok").getAsBoolean() && result.has("text");
    }

    private static int randCount(JsonObject result) {
        return result.has("rands") && result.get("rands").isJsonArray() ? result.getAsJsonArray("rands").size() : 0;
    }

    /** 「3回目:」 */
    private static String numbered(int index) {
        return (index + 1) + "回目: ";
    }

    /** 繰り返しのときは、頭の「(1D20) ＞ 」を省いて短くする。 */
    private static String shortResult(String text) {
        String t = text.replace('\n', ' ').strip();
        int arrow = t.indexOf('＞');
        if (t.startsWith("(") && arrow > 0 && arrow + 1 < t.length()) {
            return t.substring(arrow + 1).strip();
        }
        return t;
    }

    /** 「BCDice があなたにささやきました」の形で、振った人にだけ見せる。 */
    private static void whisper(ServerPlayer player, Component body) {
        com.eeeeeeruki.minecrafttweak.compat.Texts.sendSystem(player, new net.minecraft.network.chat.TranslatableComponent("commands.message.display.incoming", new net.minecraft.network.chat.TextComponent("BCDice"), body)
                .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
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
        server.execute(() -> server.tell(new TickTask(server.getTickCount(), task)));
    }

    /** rccb: 成功値を 1D100 で決めて、その値で CCB（クリティカル 5 以下・ファンブル 96 以上）の判定をする。 */
    static String rccb(int[] rolls) {
        int target = RANDOM.nextInt(100) + 1;
        int roll = RANDOM.nextInt(100) + 1;
        rolls[0] = target;
        rolls[1] = roll;
        String judge;
        if (roll <= target) {
            judge = roll <= 5 ? "クリティカル！" : "成功";
        } else {
            judge = roll >= 96 ? "ファンブル！" : "失敗";
        }
        return "成功値決定ロール: " + target + ", 判定ロール: " + roll + " (" + judge + ")";
    }

    private static MutableComponent prefix() {
        return new net.minecraft.network.chat.TextComponent("[BCDice] ").withStyle(ChatFormatting.GOLD);
    }

    private static void broadcast(MinecraftServer server, ServerPlayer player, Component body) {
        MutableComponent line = prefix();
        if (player != null) {
            line.append(player.getDisplayName()).append(": ");
        }
        line.append(body);
        server.getPlayerList().broadcastMessage(line, net.minecraft.network.chat.ChatType.SYSTEM, net.minecraft.Util.NIL_UUID);
    }

    /** 通信のたびに作る（ずっと持っていると、使わない間もスレッドとメモリが残るため）。 */
    private static HttpClient client() {
        return HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8))
                .followRedirects(HttpClient.Redirect.NORMAL).build();
    }

    private static JsonObject get(String url) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(10))
                .header("User-Agent", "minEcraft-twEEk (Minecraft mod; https://github.com/EeeeeeruKi/EC-mod)")
                .GET().build();
        HttpResponse<String> response = client().send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (response.statusCode() >= 500) {
            throw new IllegalStateException("HTTP " + response.statusCode());
        }
        try {
            return new com.google.gson.JsonParser().parse(response.body()).getAsJsonObject();
        } catch (Exception e) {
            if (response.statusCode() != 200) {
                throw new IllegalStateException("HTTP " + response.statusCode());
            }
            throw e;
        }
    }

    private static JsonObject roll(String api, String system, String command) throws Exception {
        String url = api + "/v2/game_system/" + URLEncoder.encode(system, StandardCharsets.UTF_8)
                + "/roll?command=" + URLEncoder.encode(command, StandardCharsets.UTF_8);
        return get(url);
    }

    /** 同じコマンドを n 回振る（5回ずつまとめて送る）。順番はそのまま。 */
    private static java.util.List<JsonObject> rollMany(String api, String system, String command, int n) throws Exception {
        java.util.List<JsonObject> out = new java.util.ArrayList<>();
        if (n == 1) {
            out.add(roll(api, system, command));
            return out;
        }
        HttpClient http = client();
        String url = api + "/v2/game_system/" + URLEncoder.encode(system, StandardCharsets.UTF_8)
                + "/roll?command=" + URLEncoder.encode(command, StandardCharsets.UTF_8);
        for (int start = 0; start < n; start += 5) {
            java.util.List<java.util.concurrent.CompletableFuture<HttpResponse<String>>> batch = new java.util.ArrayList<>();
            for (int k = start; k < Math.min(n, start + 5); k++) {
                HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                        .timeout(Duration.ofSeconds(10))
                        .header("User-Agent", "minEcraft-twEEk (Minecraft mod; https://github.com/EeeeeeruKi/EC-mod)")
                        .GET().build();
                batch.add(http.sendAsync(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)));
            }
            for (java.util.concurrent.CompletableFuture<HttpResponse<String>> f : batch) {
                HttpResponse<String> response = f.get(15, java.util.concurrent.TimeUnit.SECONDS);
                if (response.statusCode() >= 500) {
                    throw new IllegalStateException("HTTP " + response.statusCode());
                }
                JsonObject o;
                try {
                    o = new com.google.gson.JsonParser().parse(response.body()).getAsJsonObject();
                } catch (Exception e) {
                    o = null;
                }
                out.add(o);
            }
            if (start == 0 && !ok(out.get(0))) {
                return out; // コマンドではなかった
            }
        }
        return out;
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
                    JsonObject info = get(api + "/v2/game_system/" + URLEncoder.encode(system, StandardCharsets.UTF_8));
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
