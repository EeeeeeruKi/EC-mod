package com.eeeeeeruki.minecrafttweak.paper;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * BCDice（mod 版の DiceBot・DiceThrow と同じ動き）。
 * チャットのダイスコマンドを BCDice-API で振って、結果をチャットに出す。「x5 1d20」のように繰り返せる。
 * twEEk を入れている近くの人には、投げたダイスの見た目と音（@dice）も送る。
 */
final class DiceBot implements Listener {
    private static final String F = "dice_bot";
    private static final Pattern FALLBACK = Pattern.compile(
            "^S?([+\\-(]*\\d+|\\d+B\\d+|\\d+R\\d+|\\d+U\\d+|C[+\\-(]*\\d+|CHOICE|D66|(REPEAT|REP|X)\\d+|CCB|CC|RESB|RES|CBRB|CBR)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern REPEAT = Pattern.compile("^[xX](\\d{1,4})$");
    private static final int RCCB_PUBLIC = 10, ROLL_PUBLIC = 10, MAX_REPEAT = 10, PER_LINE = 3, RCCB_THROWN = 4;
    private static final int MAX_DICE = 20;
    private static final double RANGE = 64;
    private static final int NORMAL = 0, TENS = 1, ONES = 2, D100 = 3;
    private static final int SOUND_NONE = 0, SOUND_ONE = 1, SOUND_MANY = 2;
    private static final long DELAY_TICKS = 6;
    private static final String UA = "minEcraft-twEEk (Paper plugin; https://github.com/EeeeeeruKi/EC-mod)";

    private final TweakPlugin plugin;
    private final Random random = new Random();
    private final ExecutorService pool = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "minEcraft twEEk BCDice");
        t.setDaemon(true);
        return t;
    });
    private final Map<UUID, Long> lastSound = new HashMap<>();
    private volatile Pattern pattern;
    private volatile String patternKey = "";
    private volatile boolean loadingPattern;

    DiceBot(TweakPlugin plugin) {
        this.plugin = plugin;
    }

    void shutdown() {
        pool.shutdownNow();
    }

    private String system() {
        return plugin.settings.text(F, "game_system", "Cthulhu");
    }

    private String api() {
        String s = plugin.settings.text(F, "api_url", "https://bcdice.onlinesession.app");
        while (s.endsWith("/")) {
            s = s.substring(0, s.length() - 1);
        }
        return s;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onAsyncChat(AsyncChatEvent event) {
        String raw = PlainTextComponentSerializer.plainText().serialize(event.originalMessage());
        Player player = event.getPlayer();
        Bukkit.getScheduler().runTask(plugin, () -> onChat(player, raw));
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

    private static void tooFast(Player player, String command) {
        if (DICE_LIKE.matcher(command).find()) {
            player.sendMessage(prefix().append(Msg.t("minecrafttweak.dicebot.wait", "少し待ってから振ってください。", NamedTextColor.RED)));
        }
    }

    /** チャットが送られたとき（メインスレッド）。 */
    void onChat(Player player, String message) {
        if (!plugin.settings.on(F) || message == null) {
            return;
        }
        String text = message.strip();
        if (text.isEmpty()) {
            return;
        }
        String[] words = text.split("\\s+", 3);
        String command = words[0];
        int times = 1;
        Matcher rep = REPEAT.matcher(command);
        if (rep.matches() && words.length >= 2) {
            times = Integer.parseInt(rep.group(1));
            if (times < 1) {
                return;
            }
            times = Math.min(times, MAX_REPEAT);
            command = words[1];
        }
        int n = times;
        if (command.equalsIgnoreCase("rccb")) {
            if (!allow(player.getUniqueId(), n)) {
                tooFast(player, command);
                return;
            }
            List<String> results = new ArrayList<>();
            List<int[]> dice = new ArrayList<>();
            for (int k = 0; k < n; k++) {
                int[] rolls = new int[2];
                results.add(rccb(rolls));
                if (k < RCCB_THROWN) {
                    dice.add(new int[]{100, rolls[0], D100});
                    dice.add(new int[]{100, rolls[1], D100});
                }
            }
            later(() -> {
                if (n == 1) {
                    broadcast(player, Component.text(results.get(0)));
                } else {
                    for (int k = 0; k < n; k++) {
                        Component line = Component.text(numbered(k) + results.get(k));
                        if (k < RCCB_PUBLIC) {
                            broadcast(player, line);
                        } else {
                            whisper(player, line);
                        }
                    }
                }
                send(player, dice, 1.0f, SOUND_MANY);
            });
            return;
        }
        if (!currentPattern().matcher(command).find()) {
            return;
        }
        if (!allow(player.getUniqueId(), n)) {
            tooFast(player, command);
            return;
        }
        String system = system(), api = api(), cmd = command;
        pool.submit(() -> {
            try {
                List<JsonObject> results = rollMany(api, system, cmd, n);
                JsonObject first = results.get(0);
                if (!ok(first)) {
                    return; // コマンドではなかった
                }
                boolean secret = false;
                List<String> texts = new ArrayList<>();
                for (JsonObject r : results) {
                    if (!ok(r)) {
                        texts.add("?");
                        continue;
                    }
                    secret |= r.has("secret") && r.get("secret").getAsBoolean();
                    texts.add(r.get("text").getAsString());
                }
                boolean isSecret = secret;
                Bukkit.getScheduler().runTaskLater(plugin, () -> show(player, n, results, texts, isSecret), DELAY_TICKS);
            } catch (Exception e) {
                Bukkit.getScheduler().runTask(plugin, () -> player.sendMessage(prefix().append(Msg.t("minecrafttweak.dicebot.error",
                        "BCDice につながりませんでした（" + e.getMessage() + "）", NamedTextColor.RED, Component.text(String.valueOf(e.getMessage()))))));
            }
        });
    }

    private void show(Player player, int n, List<JsonObject> results, List<String> texts, boolean secret) {
        if (!player.isOnline()) {
            return;
        }
        if (n == 1) {
            String out = texts.get(0);
            if (secret) {
                player.sendMessage(prefix().append(Msg.t("minecrafttweak.dicebot.secret_self", "(シークレット) " + out, null, Component.text(out))));
                broadcastAll(Msg.t("minecrafttweak.dicebot.secret_others", player.getName() + " がシークレットダイスを振りました", null, player.displayName()));
            } else {
                broadcast(player, Component.text(out));
                send(player, fromRands(results.get(0)), 0.75f, randCount(results.get(0)) <= 1 ? SOUND_ONE : SOUND_MANY);
            }
            return;
        }
        for (int start = 0; start < n; start += PER_LINE) {
            boolean pub = !secret && start < ROLL_PUBLIC;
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
                broadcast(player, Component.text(sb.toString()));
            } else if (secret) {
                player.sendMessage(prefix().append(Msg.t("minecrafttweak.dicebot.secret_self", "(シークレット) " + sb, null, Component.text(sb.toString()))));
            } else {
                whisper(player, Component.text(sb.toString()));
            }
            start = end - PER_LINE;
        }
        if (secret) {
            broadcastAll(Msg.t("minecrafttweak.dicebot.secret_others", player.getName() + " がシークレットダイスを振りました", null, player.displayName()));
            return;
        }
        List<int[]> dice = new ArrayList<>();
        for (int k = 0; k < Math.min(n, ROLL_PUBLIC); k++) {
            dice.addAll(fromRands(results.get(k)));
        }
        send(player, dice, 0.75f, SOUND_MANY);
    }

    private void later(Runnable task) {
        Bukkit.getScheduler().runTaskLater(plugin, task, DELAY_TICKS);
    }

    private String rccb(int[] rolls) {
        int target = random.nextInt(100) + 1;
        int roll = random.nextInt(100) + 1;
        rolls[0] = target;
        rolls[1] = roll;
        String judge = roll <= target ? (roll <= 5 ? "クリティカル！" : "成功") : (roll >= 96 ? "ファンブル！" : "失敗");
        return "成功値決定ロール: " + target + ", 判定ロール: " + roll + " (" + judge + ")";
    }

    private static Component prefix() {
        return Component.text("[BCDice] ", NamedTextColor.GOLD);
    }

    private static void broadcast(Player player, Component body) {
        Bukkit.broadcast(prefix().append(player.displayName()).append(Component.text(": ")).append(body));
    }

    private static void broadcastAll(Component body) {
        Bukkit.broadcast(prefix().append(body));
    }

    private static void whisper(Player player, Component body) {
        player.sendMessage(Component.translatable("commands.message.display.incoming", Component.text("BCDice"), body)
                .color(NamedTextColor.GRAY).decorate(net.kyori.adventure.text.format.TextDecoration.ITALIC));
    }

    private static String numbered(int index) {
        return (index + 1) + "回目: ";
    }

    private static String shortResult(String text) {
        String t = text.replace('\n', ' ').strip();
        int arrow = t.indexOf('＞');
        if (t.startsWith("(") && arrow > 0 && arrow + 1 < t.length()) {
            return t.substring(arrow + 1).strip();
        }
        return t;
    }

    private static boolean ok(JsonObject r) {
        return r != null && r.has("ok") && r.get("ok").getAsBoolean() && r.has("text");
    }

    private static int randCount(JsonObject r) {
        return r.has("rands") && r.get("rands").isJsonArray() ? r.getAsJsonArray("rands").size() : 0;
    }

    // ---------------------------------------------------------------- BCDice-API

    private static HttpClient client() {
        return HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).followRedirects(HttpClient.Redirect.NORMAL).build();
    }

    private static HttpRequest request(String url) {
        return HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(10)).header("User-Agent", UA).GET().build();
    }

    private static JsonObject parse(HttpResponse<String> response) {
        if (response.statusCode() >= 500) {
            throw new IllegalStateException("HTTP " + response.statusCode());
        }
        try {
            return JsonParser.parseString(response.body()).getAsJsonObject();
        } catch (RuntimeException e) {
            if (response.statusCode() != 200) {
                throw new IllegalStateException("HTTP " + response.statusCode());
            }
            throw e;
        }
    }

    private static List<JsonObject> rollMany(String api, String system, String command, int n) throws Exception {
        String url = api + "/v2/game_system/" + URLEncoder.encode(system, StandardCharsets.UTF_8)
                + "/roll?command=" + URLEncoder.encode(command, StandardCharsets.UTF_8);
        HttpClient http = client();
        List<JsonObject> out = new ArrayList<>();
        for (int start = 0; start < n; start += 5) {
            List<CompletableFuture<HttpResponse<String>>> batch = new ArrayList<>();
            for (int k = start; k < Math.min(n, start + 5); k++) {
                batch.add(http.sendAsync(request(url), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)));
            }
            for (CompletableFuture<HttpResponse<String>> f : batch) {
                JsonObject o;
                try {
                    o = parse(f.get(15, TimeUnit.SECONDS));
                } catch (IllegalStateException e) {
                    throw e;
                } catch (RuntimeException e) {
                    o = null;
                }
                out.add(o);
            }
            if (start == 0 && !ok(out.get(0))) {
                return out;
            }
        }
        return out;
    }

    private Pattern currentPattern() {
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
            String api = api(), system = system();
            pool.submit(() -> {
                try {
                    JsonObject info = parse(client().send(request(api + "/v2/game_system/" + URLEncoder.encode(system, StandardCharsets.UTF_8)),
                            HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)));
                    if (info != null && info.has("command_pattern")) {
                        pattern = Pattern.compile(info.get("command_pattern").getAsString().replace("\\A", "^").replace("\\z", "$"),
                                Pattern.CASE_INSENSITIVE);
                    }
                } catch (Exception e) {
                    plugin.getLogger().warning("BCDice のコマンドの形を読めませんでした（" + system + "）: " + e);
                } finally {
                    loadingPattern = false;
                }
            });
        }
        return FALLBACK;
    }

    // ---------------------------------------------------------------- ダイスの見た目と音（twEEk を入れている人だけ）

    static List<int[]> fromRands(JsonObject result) {
        List<int[]> dice = new ArrayList<>();
        if (result == null || !result.has("rands") || !result.get("rands").isJsonArray()) {
            return dice;
        }
        for (JsonElement e : result.getAsJsonArray("rands")) {
            int sides, value;
            String kind = "normal";
            try {
                if (e.isJsonObject()) {
                    JsonObject o = e.getAsJsonObject();
                    sides = o.get("sides").getAsInt();
                    value = o.get("value").getAsInt();
                    if (o.has("kind")) {
                        kind = o.get("kind").getAsString();
                    }
                } else if (e.isJsonArray() && e.getAsJsonArray().size() >= 2) {
                    value = e.getAsJsonArray().get(0).getAsInt();
                    sides = e.getAsJsonArray().get(1).getAsInt();
                } else {
                    continue;
                }
            } catch (RuntimeException ex) {
                continue;
            }
            if ("tens_d10".equals(kind)) {
                dice.add(new int[]{10, Math.floorMod(value / 10, 10) * 10, TENS});
            } else if ("d9".equals(kind)) {
                dice.add(new int[]{10, Math.floorMod(value, 10), ONES});
            } else if (sides == 100 && value >= 1 && value <= 100) {
                dice.add(new int[]{10, (value % 100) / 10 * 10, TENS});
                dice.add(new int[]{10, value % 10, ONES});
            } else if ((sides == 4 || sides == 6 || sides == 8 || sides == 10 || sides == 12 || sides == 20) && value >= 1 && value <= sides) {
                dice.add(new int[]{sides, value, NORMAL});
            }
            if (dice.size() >= MAX_DICE) {
                break;
            }
        }
        return dice;
    }

    private int soundFor(Player thrower, int sound) {
        if (sound == SOUND_NONE || !plugin.settings.bool(F, "dice_sound", true)) {
            return SOUND_NONE;
        }
        long now = System.currentTimeMillis();
        long cooldown = (long) (plugin.settings.number(F, "sound_cooldown", 3.0, 0.0, 60.0) * 1000);
        Long last = lastSound.get(thrower.getUniqueId());
        if (last != null && now - last < cooldown) {
            return SOUND_NONE;
        }
        if (lastSound.size() > 1024) {
            lastSound.clear();
        }
        lastSound.put(thrower.getUniqueId(), now);
        return sound;
    }

    /** 近くの twEEk を入れている人に、投げたダイス（と音）を送る（mod 版の DiceThrow.send と同じ形）。 */
    private void send(Player thrower, List<int[]> dice, float size, int sound) {
        if (!plugin.settings.bool(F, "dice_effect", true)) {
            dice = List.of();
        }
        int snd = soundFor(thrower, sound);
        if (dice.isEmpty() && snd == SOUND_NONE) {
            return;
        }
        var loc = thrower.getLocation();
        JsonObject root = new JsonObject();
        root.addProperty("e", thrower.getEntityId());
        root.addProperty("x", loc.getX());
        root.addProperty("y", thrower.getEyeLocation().getY());
        root.addProperty("z", loc.getZ());
        root.addProperty("yaw", loc.getYaw());
        root.addProperty("pitch", loc.getPitch());
        root.addProperty("s", size);
        JsonArray list = new JsonArray();
        for (int i = 0; i < dice.size() && i < MAX_DICE; i++) {
            JsonArray d = new JsonArray();
            d.add(dice.get(i)[0]);
            d.add(dice.get(i)[1]);
            d.add(dice.get(i)[2]);
            list.add(d);
        }
        root.add("d", list);
        if (snd != SOUND_NONE) {
            root.addProperty("snd", snd);
        }
        byte[] data = root.toString().getBytes(StandardCharsets.UTF_8);
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (Net.modded(p) && p.getWorld().equals(thrower.getWorld()) && p.getLocation().distanceSquared(loc) <= RANGE * RANGE) {
                plugin.net.sendData(p, "@dice", 0, 1, data);
            }
        }
    }
}
