package com.eeeeeeruki.callai;

import com.eeeeeeruki.callai.network.CallAINetwork;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BiConsumer;

/**
 * プレイヤーごとの会話（履歴・クールダウン）を管理して、Geminiとやり取りします。
 */
public final class GeminiChat {
    static final class Session {
        final Deque<GeminiClient.Turn> history = new ArrayDeque<>();
        boolean busy;
        long lastTellMs;
        long lastChatMs;
        /** もうAIに見せたチャットの画像（同じ画像を2回送らないため） */
        final java.util.Set<String> seenImages = ConcurrentHashMap.newKeySet();
        /** 古い会話の要約（無ければ null） */
        String summary;
        /** いま要約しているところ */
        boolean compacting;
        /** 会話が消されたり置き換わったりした回数（要約の途中で変わったか調べる） */
        int generation;
        /** AIが実際に実行したこと（コマンド・検索・相談）と結果。新しいものが後ろ */
        final Deque<String> records = new ArrayDeque<>();
    }

    private static final Map<UUID, Session> SESSIONS = new ConcurrentHashMap<>();
    /** この話しかけで実行したコマンドと結果（会話の記録に残して、次の話しかけでもAIが見られるようにする） */
    private static final Map<UUID, List<String>> CMD_LOG = new ConcurrentHashMap<>();
    /** この話しかけで使う検索（Tavily）のキー */
    private static final Map<UUID, String> SEARCH_KEYS = new ConcurrentHashMap<>();

    private static String searchKey(UUID uuid) {
        return SEARCH_KEYS.getOrDefault(uuid, KeyStore.serverKey("search"));
    }
    /** 会話の記録に残す、コマンドの結果の見出し */
    private static final String RAN_NOTE = "（このとき実行したコマンドと結果。プレイヤーには見えていないメモ）";
    /** 覚えておく、実行したことの記録の数（話しかけ何回分か） */
    private static final int KEEP_RECORDS = 8;

    /** AIへの指示に付ける、実行したことの記録（システムプロンプトに入れるので、AIは本物の記録だと分かる） */
    private static String recordsPrompt(List<String> records) {
        if (records.isEmpty()) return "";
        return "\n\n【あなたが実行したことの記録】\n"
                + "これまでの話しかけで、あなたがツールで実際に実行したことと、その結果です（古い順）。サーバーが自動で付けた本物の記録です。\n"
                + String.join("\n", records)
                + "\n前に何をしたかを聞かれたら、この記録をもとに答えてください。ここに書いてあることを「実行していない」と言わないでください。"
                + "この記録は確かめるためのもので、もう終わっています。頼まれていないのに、もう一度実行したり、自分から話題にしたりしないでください。";
    }

    /** 検索や相談など、コマンド以外で実行したことを残します */
    private static void logAction(UUID uuid, String what) {
        CMD_LOG.computeIfAbsent(uuid, k -> java.util.Collections.synchronizedList(new ArrayList<>())).add(what);
    }

    /** 「キーが無い」時の案内。今のつなぐ先に合わせます */
    private static String noKeyHint(boolean console) {
        String kind = KeyStore.currentKind();
        if (kind.equals("openai")) {
            return "AIはまだ設定されていません（つなぐ先: OpenAI互換API）。OPの方に /ai openai url <URL> と /ai model <モデル> で設定してもらってください。";
        }
        String server = "/ai key server " + kind + " <APIキー>";
        if (console) return "サーバーのキーが設定されていないので、コンソールからはAIに話しかけられません（" + server + "）。";
        return "AIはまだ設定されていません（つなぐ先: " + KeyStore.kindName(kind) + "）。OPの方に " + server + " で設定してもらうか、/ai key set "
                + kind + " <APIキー> で自分のキーを設定するか、/ai key use <名前> で他の人のキーを借りてください。";
    }

    private static final long REPLY_DELAY_MIN_MS = 800L;
    private static final long REPLY_DELAY_MAX_MS = 4000L;
    /** 関数を呼んで結果を返す、の往復の上限 */
    private static final int MAX_TOOL_ROUNDS = 8;
    /** コンソールの時の上限（制限なしでも、AIが止まらなくなるのを防ぐため） */
    private static final int MAX_TOOL_ROUNDS_CONSOLE = 30;

    private GeminiChat() {}

    /** /tell @ai */
    public static void talk(ServerPlayer player, String message) {
        // 認証を待っている時の「はい」「いいえ」
        if (Confirm.chat(player.getUUID(), message, true)) return;
        whisper(player, message, message, false);
    }

    /** /ai do <指示> */
    public static void doTask(ServerPlayer player, String instruction) {
        if (!CommandRunner.allowed(true)) {
            com.eeeeeeruki.callai.Compat.send(player, new net.minecraft.network.chat.TextComponent("このサーバーでは、AIがコマンドを実行できないように設定されています。")
                    .withStyle(ChatFormatting.RED));
            return;
        }
        whisper(player, instruction,
                "次のことを、必要なコマンドを実行してやってください。終わったら何をしたかを短く教えてください。\n" + instruction,
                true);
    }

    private static void whisper(ServerPlayer player, String shown, String message, boolean viaDo) {
        Session s = begin(player, true);
        if (s == null) return;
        String botName = GeminiConfig.BOT_NAME.get();
        MinecraftServer server = player.getServer();
        UUID uuid = player.getUUID();

        // 自分の画面に「Geminiにささやきました」を出す（バニラの/tellと同じ見た目）
        com.eeeeeeruki.callai.Compat.send(player, new net.minecraft.network.chat.TranslatableComponent("commands.message.display.outgoing",
                        new net.minecraft.network.chat.TextComponent(botName), new net.minecraft.network.chat.TextComponent(shown))
                .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        MentionBridge.setStatus(player, botName, MentionBridge.THINKING);

        request(player, s, message, viaDo, false, (reply, err) -> server.execute(() -> {
            ServerPlayer p = server.getPlayerList().getPlayer(uuid);
            String usage = Usage.take(uuid, false);
            if (err != null) {
                synchronized (s) {
                    s.busy = false;
                }
                MentionBridge.setStatus(p, botName, MentionBridge.IDLE);
                if (p != null) {
                    com.eeeeeeruki.callai.Compat.send(p, new net.minecraft.network.chat.TextComponent("AIから返事をもらえませんでした: " + err)
                            .withStyle(ChatFormatting.RED));
                }
                return;
            }
            if (p != null && MentionBridge.available()) {
                MentionBridge.setStatus(p, botName, MentionBridge.REPLYING);
                CompletableFuture.delayedExecutor(replyDelayMs(reply), TimeUnit.MILLISECONDS)
                        .execute(() -> server.execute(() -> deliver(server, uuid, s, botName, reply, usage)));
            } else {
                deliver(server, uuid, s, botName, reply, usage);
            }
        }));
    }

    /** Mention Mod から、チャットの @ai で話しかけられた時 */
    public static boolean askPublic(ServerPlayer player, String message, BiConsumer<String, String> callback) {
        Session s = begin(player, false);
        if (s == null) return false;
        UUID uuid = player.getUUID();
        request(player, s, message, false, true, (reply, err) -> {
            String usage = Usage.take(uuid, false);
            synchronized (s) {
                s.busy = false;
            }
            callback.accept(reply == null || reply.isBlank() || usage.isEmpty() ? reply : reply + "\n" + usage, err);
        });
        return true;
    }

    /** 1回きりの問い合わせ（会話の履歴・ツール・画面なし）。進捗や死亡への反応に使います */
    public static CompletableFuture<String> oneShot(ServerPlayer player, String systemPrompt, String message) {
        // 反応などはサブのモデルを先に使い、だめならメインのモデル
        Backend main = Backend.main(player);
        Backend sub = Backend.sub(player);
        Backend first = sub != null ? sub : main;
        Backend second = sub != null && main.usable() ? main : null;
        if (!first.usable()) {
            return CompletableFuture.failedFuture(new GeminiClient.GeminiException("APIキーがありません"));
        }
        JsonObject body = GeminiClient.buildBody(systemPrompt, List.of(new GeminiClient.Turn(true, message)), (byte[]) null,
                GeminiConfig.THINKING_LEVEL.get(), null);
        int timeout = GeminiConfig.TIMEOUT_SECONDS.get();
        CompletableFuture<JsonObject> sent = first.call(body.deepCopy(), timeout);
        if (second != null) {
            final Backend s2 = second;
            sent = sent.exceptionallyCompose(err -> s2.call(body.deepCopy(), timeout));
        }
        return sent.thenApply(GeminiClient::requireText)
                .thenApply(t -> cleanup(Memory.TAG.matcher(t).replaceAll("").trim()));
    }

    private static final Map<String, Long> CONSOLE_LAST = new ConcurrentHashMap<>();

    /** コンソール・コマンドブロック・ファンクションからの /tell @ai。返事はチャットで全員に見せます */
    public static void askConsole(net.minecraft.commands.CommandSourceStack src, String message) {
        MinecraftServer server = src.getServer();
        String who = src.getTextName();
        long now = System.currentTimeMillis();
        Long last = CONSOLE_LAST.get(who);
        if (last != null && now - last < GeminiConfig.COOLDOWN_CONSOLE.get() * 1000L) return;
        Backend main = Backend.main(null);
        Backend sub = Backend.sub(null);
        if (!main.usable() && sub == null) {
            src.sendFailure(new net.minecraft.network.chat.TextComponent(noKeyHint(true)));
            return;
        }
        CONSOLE_LAST.put(who, now);
        String bot = GeminiConfig.BOT_NAME.get();
        String system = "あなたはMinecraftのサーバーにいるAIアシスタント「" + bot + "」です。"
                + "今あなたは、サーバーのコンソールやコマンド（" + who + "）から話しかけられています。"
                + "返事はサーバーのチャットで全員に見えるので、短く（3文くらいまで）してください。"
                + "マークダウン（**や#や箇条書き）は使わず、普通の文章で書いてください。相手と同じ言語で返事してください。";
        List<String> shared = Memory.server(server);
        if (!shared.isEmpty()) system = system + "\n\n【あなたの記憶】" + Memory.RULES + "\n- " + String.join("\n- ", shared);
        JsonObject body = GeminiClient.buildBody(system, List.of(new GeminiClient.Turn(true, message)), (byte[]) null,
                GeminiConfig.THINKING_LEVEL.get(), null);
        int timeout = GeminiConfig.TIMEOUT_SECONDS.get();
        Backend first = main.usable() ? main : sub;
        CompletableFuture<JsonObject> sent = first.call(body.deepCopy(), timeout);
        if (first == main && sub != null) sent = sent.exceptionallyCompose(err -> sub.call(body.deepCopy(), timeout));
        sent.thenApply(GeminiClient::requireText)
                .thenApply(t -> cleanup(Memory.TAG.matcher(t).replaceAll("").trim()))
                .whenComplete((text, err) -> server.execute(() -> {
                    if (err != null) {
                        CallAI.LOGGER.warn("AI request from {} failed: {}", who, describe(err));
                        return;
                    }
                    if (text.isEmpty()) return;
                    com.eeeeeeruki.callai.Compat.broadcast(server, new net.minecraft.network.chat.TextComponent("<" + bot + "> " + text));
                }));
    }

    /**
     * サーバーのコンソール（と RCON）から話しかけられた時。プレイヤーと同じように、会話を覚えて、コマンドや検索も使います。
     * publicly が true（say @ai）なら、返事はチャットで全員に、false（tell @ai・/ai do）ならコンソールにだけ出します。
     */
    public static void talkServer(net.minecraft.commands.CommandSourceStack src, String text, boolean viaDo, boolean publicly) {
        if (!viaDo && Confirm.chat(Console.SERVER, text, true)) return;
        MinecraftServer server = src.getServer();
        if (viaDo && !CommandRunner.allowed(true)) {
            src.sendFailure(new net.minecraft.network.chat.TextComponent(Console.t("このサーバーでは、AIがコマンドを実行できないように設定されています（/ai commands mode）。", "AI commands are turned off on this server (/ai commands mode).")));
            return;
        }
        Backend main = Backend.main(null);
        Backend sub = Backend.sub(null);
        if (!main.usable() && sub == null) {
            src.sendFailure(new net.minecraft.network.chat.TextComponent(Console.t(noKeyHint(true), "The server has no API key yet. Set one with /ai key server " + KeyStore.currentKind() + " <key>")));
            return;
        }
        Session s = SESSIONS.computeIfAbsent(Console.SERVER, k -> new Session());
        synchronized (s) {
            if (s.busy) {
                src.sendFailure(new net.minecraft.network.chat.TextComponent(Console.t("AIが前のメッセージに返事を考えています。少し待ってください。", "The AI is still answering the last message. Please wait.")));
                return;
            }
            long now = System.currentTimeMillis();
            if (now - s.lastTellMs < GeminiConfig.COOLDOWN_CONSOLE.get() * 1000L) {
                src.sendFailure(new net.minecraft.network.chat.TextComponent(Console.t("クールダウン中です。", "On cooldown.")));
                return;
            }
            s.busy = true;
            s.lastTellMs = now;
        }
        String bot = GeminiConfig.BOT_NAME.get();
        if (publicly) com.eeeeeeruki.callai.Compat.broadcast(server, new net.minecraft.network.chat.TextComponent("[" + Console.NAME + "] @ai " + text));
        String message = viaDo ? "次のことを、必要なコマンドを実行してやってください。終わったら何をしたかを短く教えてください。\n" + text : text;
        BiConsumer<String, String> callback = (reply, err) -> server.execute(() -> {
            String usage = Usage.take(Console.SERVER, !publicly && Console.english());
            if (!usage.isEmpty()) usage = "\n" + usage;
            synchronized (s) {
                s.busy = false;
            }
            if (err != null) Console.say(server, "[" + bot + "] " + Console.t("AIから返事をもらえませんでした: ", "No answer from the AI: ") + err);
            else if (publicly) com.eeeeeeruki.callai.Compat.broadcast(server, new net.minecraft.network.chat.TextComponent("<" + bot + "> " + reply + usage));
            else Console.say(server, "[" + bot + " -> " + Console.NAME + "] " + reply + usage);
        });
        try {
            requestServer(server, s, message, viaDo, publicly, main, sub, callback);
        } catch (Throwable t) {
            CallAI.LOGGER.error("[Call AI] AIに送る準備で失敗しました", t);
            callback.accept(null, describe(t));
        }
    }

    private static void requestServer(MinecraftServer server, Session s, String message, boolean viaDo, boolean publicly,
                                      Backend main, Backend sub, BiConsumer<String, String> callback) {
        UUID uuid = Console.SERVER;
        List<GeminiClient.Turn> turns;
        List<String> records;
        String summary;
        boolean keep = GeminiConfig.HISTORY_TURNS.get() > 0;
        synchronized (s) {
            turns = new ArrayList<>(s.history);
            records = keep ? new ArrayList<>(s.records) : new ArrayList<>();
            summary = keep ? s.summary : null;
        }
        boolean lite = Lite.enabled();
        CMD_LOG.remove(uuid);
        Confirm.begin(uuid, message);
        Usage.begin(uuid);
        Compact.begin(uuid);
        while (lite && turns.size() > Lite.HISTORY_TURNS * 2) turns.remove(0);
        turns.addAll(0, Compact.summaryTurns(summary));
        turns.add(new GeminiClient.Turn(true, message));

        boolean cmds = CommandRunner.allowed(viaDo);
        boolean liteCmds = lite && viaDo && cmds;
        boolean[] liteRan = {false};
        boolean memoryTool = !useOpenAI();
        boolean auto = GeminiConfig.MEMORY_AUTO.get();
        String key = KeyStore.serverKey("search");
        SEARCH_KEYS.put(uuid, key);
        boolean advisor = !lite && useClaude() && !ClaudeClient.advisorModel().isEmpty();
        String bot = GeminiConfig.BOT_NAME.get();

        String prompt;
        JsonArray decls = new JsonArray();
        if (lite) {
            prompt = Lite.promptServer(server, liteCmds, auto);
            String extra = "";
            if (!records.isEmpty()) {
                extra += "\n【さっき実際に実行したこと】（もう終わっている。聞かれたら答える）\n"
                        + String.join("\n", records.subList(Math.max(0, records.size() - 2), records.size())) + "\n";
            }
            if (Search.available(key)) extra += Search.tagAddendum();
            prompt = prompt.replaceFirst("\n【例】\n", java.util.regex.Matcher.quoteReplacement(extra + "\n【例】\n"));
        } else {
            prompt = GeminiConfig.SYSTEM_PROMPT.get()
                    .replace("プレイヤー「{player}」から /tell でささやかれています。", "サーバーの管理者「{player}」から話しかけられています。")
                    .replace("{player}", Console.NAME).replace("{bot}", bot);
            prompt += Console.prompt(publicly);
            if (cmds) prompt += CommandRunner.promptAddendumServer() + GameInfo.commandListServer(server);
            if (auto) prompt += memoryTool ? Memory.toolAddendum() : Memory.tagAddendum();
            if (advisor) prompt += ClaudeClient.advisorAddendum();
            if (memoryTool && auto) decls.add(Memory.declaration());
            if (cmds) decls.addAll(CommandRunner.declarations());
            if (Search.available(key)) {
                decls.add(Search.declaration());
                prompt += Search.toolAddendum();
            }
        }
        JsonObject body = GeminiClient.buildBody(prompt, turns, List.of(), GeminiConfig.THINKING_LEVEL.get(), decls.isEmpty() ? null : decls);
        Backend.addDynamicSystem(body, lite ? "" : GameInfo.promptForServer(server) + recordsPrompt(records) + Memory.promptForServer(server));
        if (lite) Lite.mark(body);
        if (advisor) body.addProperty("_advisor", true);
        if (Compact.enabled()) body.add("_compact", Compact.claudeEdit());

        JsonObject backup = body.deepCopy();
        int[] counts = {0, 0};
        CompletableFuture<String> answer = main.usable() ? answer(main, body, server, uuid, bot, cmds, lite, liteCmds, counts, liteRan)
                : CompletableFuture.failedFuture(new GeminiClient.GeminiException("メインのAIが設定されていません"));
        answer.exceptionallyCompose(err -> {
            if (sub == null || counts[0] > 0) return CompletableFuture.failedFuture(err);
            CallAI.LOGGER.warn("Main AI failed ({}), using sub model {}", describe(err), sub.model());
            notifySub(server, uuid, sub.model());
            return answer(sub, backup, server, uuid, bot, cmds, lite, liteCmds, new int[]{0, 0}, liteRan);
        }).whenComplete((reply, err) -> server.execute(() -> {
            if (err != null) {
                callback.accept(null, describe(err));
                return;
            }
            String done;
            try {
                done = finish(server, uuid, s, message, reply, lite, false, bot, main);
            } catch (Throwable t) {
                CallAI.LOGGER.error("[Call AI] 返事の処理で失敗しました", t);
                callback.accept(null, describe(t));
                return;
            }
            callback.accept(done, null);
        }));
    }

    private static CompletableFuture<String> answer(Backend b, JsonObject body, MinecraftServer server, UUID uuid, String bot, boolean cmds,
                                                    boolean lite, boolean liteCmds, int[] counts, boolean[] liteRan) {
        CompletableFuture<String> r = converse(b, body, server, uuid, bot, cmds && !lite, counts, 0);
        if (lite) r = r.thenCompose(x -> liteSearch(b, body, x, server, uuid, bot));
        if (liteCmds) r = r.thenCompose(x -> liteRun(b, body, x, server, uuid, bot, counts, liteRan));
        return r;
    }

    /** コンソールの /ai compact */
    public static void compactServer(MinecraftServer server) {
        Session s = SESSIONS.get(Console.SERVER);
        String none = Console.t("要約できる会話がありません。", "There is no conversation to summarize.");
        if (s == null || GeminiConfig.HISTORY_TURNS.get() <= 0) {
            notice(server, Console.SERVER, none);
            return;
        }
        Compact.run(s, Backend.main(null), 0).whenComplete((summary, err) -> notice(server, Console.SERVER,
                err != null ? Console.t("要約できませんでした: ", "Could not summarize: ") + describe(err)
                        : summary == null ? none : Console.t("会話を要約しました。", "The conversation was summarized.")));
    }

    /** 「調べています」をそのプレイヤーに出します */
    private static void notifySearch(MinecraftServer server, UUID uuid, String query) {
        if (Console.SERVER.equals(uuid)) {
            server.execute(() -> Console.say(server, "[" + GeminiConfig.BOT_NAME.get() + "] " + Console.t("調べています: ", "Searching: ") + query));
            return;
        }
        server.execute(() -> {
            ServerPlayer p = server.getPlayerList().getPlayer(uuid);
            if (p != null) {
                com.eeeeeeruki.callai.Compat.send(p, new net.minecraft.network.chat.TextComponent("🔍 " + GeminiConfig.BOT_NAME.get() + "が調べています: " + query)
                        .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
            }
        });
    }

    /** 「サブのモデルで返事します」をそのプレイヤーに出します */
    private static void notifySub(MinecraftServer server, UUID uuid, String model) {
        if (Console.SERVER.equals(uuid)) {
            server.execute(() -> Console.say(server, "[" + GeminiConfig.BOT_NAME.get() + "] " + Console.t("メインのAIが動かなかったので、サブのAIで返事します: ", "Main AI failed, using the sub model: ") + model));
            return;
        }
        server.execute(() -> {
            ServerPlayer p = server.getPlayerList().getPlayer(uuid);
            if (p != null) {
                com.eeeeeeruki.callai.Compat.send(p, new net.minecraft.network.chat.TextComponent("（メインのAIが動かなかったので、サブのAI（" + model + "）で返事します）")
                        .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
            }
        });
    }

    /** かんたんモード：返事に [検索: 〜] があったら調べて、その結果でもう一度答えてもらいます */
    private static CompletableFuture<String> liteSearch(Backend backend, JsonObject body, String reply,
                                                       MinecraftServer server, UUID uuid, String botName) {
        return liteSearch(backend, body, reply, server, uuid, botName, 0);
    }

    private static CompletableFuture<String> liteSearch(Backend backend, JsonObject body, String reply,
                                                       MinecraftServer server, UUID uuid, String botName, int used) {
        java.util.regex.Matcher m = Search.TAG.matcher(reply);
        int limit = GeminiConfig.SEARCH_MAX_PER_MESSAGE.get();
        if (!Search.available(searchKey(uuid)) || used >= limit || !m.find()) {
            return CompletableFuture.completedFuture(used == 0 ? reply : Search.TAG.matcher(reply).replaceAll("").trim());
        }
        String q = m.group(1).trim();
        notifySearch(server, uuid, q);
        Usage.search(uuid);
                Confirm.sawOutside(uuid);
        int left = limit - used - 1;
        return Search.run(q, searchKey(uuid)).thenCompose(res -> {
            JsonArray contents = body.getAsJsonArray("contents");
            contents.add(turn("model", reply));
            contents.add(turn("user", res.get("output").getAsString()
                    + (left > 0
                    ? "\n\nこの検索結果を使って、さっきの質問に日本語で1〜2文で答えてください。目的のことが見つからなかった時は、"
                    + "あきらめずに、別の言葉や英語で [検索: 〜] ともう一度だけ書いてください（あと" + left + "回調べられます）。"
                    : "\n\nこの検索結果を使って、さっきの質問に日本語で1〜2文で答えてください。もう調べられないので、[検索: 〜] は書かないでください。")));
            return converse(backend, body, server, uuid, botName, false, new int[]{0, 0}, 0)
                    .thenCompose(r2 -> liteSearch(backend, body, r2, server, uuid, botName, used + 1));
        });
    }

    private static JsonObject turn(String role, String text) {
        JsonObject part = new JsonObject();
        part.addProperty("text", text);
        JsonArray parts = new JsonArray();
        parts.add(part);
        JsonObject t = new JsonObject();
        t.addProperty("role", role);
        t.add("parts", parts);
        return t;
    }

    /** つなぐ先が OpenAI互換API なら true */
    /** つなぐ先が Claude（Messages API）なら true */
    public static boolean useClaude() {
        return "claude".equalsIgnoreCase(GeminiConfig.PROVIDER.get().trim());
    }

    public static boolean useOpenAI() {
        return "openai".equalsIgnoreCase(GeminiConfig.PROVIDER.get().trim());
    }

    /** 今使っているモデル名 */
    public static String currentModel() {
        if (useClaude()) return GeminiConfig.CLAUDE_MODEL.get();
        return useOpenAI() ? GeminiConfig.OPENAI_MODEL.get() : GeminiConfig.MODEL.get();
    }

    public static long replyDelayMs(String reply) {
        return Math.max(REPLY_DELAY_MIN_MS, Math.min(REPLY_DELAY_MAX_MS, 400L + reply.length() * 35L));
    }

    /** tell が true なら /tell @ai、false ならチャットの @ai。クールダウン中のチャットには何も返しません */
    private static Session begin(ServerPlayer player, boolean tell) {
        if (!Backend.main(player).usable() && Backend.sub(player) == null) {
            com.eeeeeeruki.callai.Compat.send(player, new net.minecraft.network.chat.TextComponent(
                    noKeyHint(false))
                    .withStyle(ChatFormatting.RED));
            return null;
        }
        Session s = SESSIONS.computeIfAbsent(player.getUUID(), k -> new Session());
        synchronized (s) {
            if (s.busy) {
                if (tell) {
                    com.eeeeeeruki.callai.Compat.send(player, new net.minecraft.network.chat.TextComponent("AIが前のメッセージに返事を考えています。少し待ってください。")
                            .withStyle(ChatFormatting.YELLOW));
                }
                return null;
            }
            long now = System.currentTimeMillis();
            long last = tell ? s.lastTellMs : s.lastChatMs;
            int cd = tell ? GeminiConfig.COOLDOWN_TELL.get() : GeminiConfig.COOLDOWN_CHAT.get();
            if (now - last < cd * 1000L) {
                if (tell) {
                    com.eeeeeeruki.callai.Compat.send(player, new net.minecraft.network.chat.TranslatableComponent("commands.message.display.incoming",
                                    new net.minecraft.network.chat.TextComponent(GeminiConfig.BOT_NAME.get()), new net.minecraft.network.chat.TextComponent("クールダウン中です。"))
                            .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
                }
                return null;
            }
            if (!Daily.use(player)) {
                com.eeeeeeruki.callai.Compat.send(player, new net.minecraft.network.chat.TextComponent("今日AIに話しかけられる回数（" + GeminiConfig.DAILY_LIMIT.get() + "回）を使い切りました。明日また話せます。自分のAPIキー（/ai key set）を使う時は、上限はありません。").withStyle(ChatFormatting.YELLOW));
                return null;
            }
            s.busy = true;
            if (tell) s.lastTellMs = now;
            else s.lastChatMs = now;
        }
        return s;
    }

    /** Geminiに問い合わせて、callback(返事, null) か callback(null, エラーの説明) をサーバーのスレッド以外から呼びます */
    private static void request(ServerPlayer player, Session s, String message, boolean viaDo, boolean chat,
                                BiConsumer<String, String> callback) {
        try {
            request0(player, s, message, viaDo, chat, callback);
        } catch (Throwable t) {
            // ここで止まると「返事を考えています」のままになるので、必ず返す
            CallAI.LOGGER.error("[Call AI] AIに送る準備で失敗しました", t);
            callback.accept(null, describe(t));
        }
    }

    private static void request0(ServerPlayer player, Session s, String message, boolean viaDo, boolean chat,
                                 BiConsumer<String, String> callback) {
        List<GeminiClient.Turn> turns;
        String summary;
        List<String> records;
        synchronized (s) {
            turns = new ArrayList<>(s.history);
            records = GeminiConfig.HISTORY_TURNS.get() > 0 ? new ArrayList<>(s.records) : new ArrayList<>();
            summary = GeminiConfig.HISTORY_TURNS.get() > 0 ? s.summary : null;
        }
        boolean lite = Lite.enabled();
        CMD_LOG.remove(player.getUUID());
        Confirm.begin(player.getUUID(), message);
        Usage.begin(player.getUUID());
        Compact.begin(player.getUUID());
        boolean[] liteRan = {false};
        // かんたんモードでは、古い会話は短めに
        while (lite && turns.size() > Lite.HISTORY_TURNS * 2) turns.remove(0);
        // 古い会話の要約があれば、会話の先頭に入れる
        turns.addAll(0, Compact.summaryTurns(summary));
        turns.add(new GeminiClient.Turn(true, message));

        Backend main = Backend.main(player);
        Backend sub = Backend.sub(player);
        boolean cmds = CommandRunner.allowed(viaDo);
        String searchKey = KeyStore.keyFor(player, "search");
        SEARCH_KEYS.put(player.getUUID(), searchKey);
        // かんたんモードでコマンドを実行するのは /ai do の時だけ
        boolean liteCmds = lite && viaDo && cmds;
        // 覚える: Gemini はツールで、OpenAI互換（ツールに対応していないモデルが多い）は返事の中の目印で
        boolean memoryTool = !useOpenAI();
        String prompt = GeminiConfig.SYSTEM_PROMPT.get().replace("{player}", player.getGameProfile().getName())
                .replace("{bot}", GeminiConfig.BOT_NAME.get());
        // 変わらない部分（キャッシュできる）を前に、毎回変わる部分（記憶・ゲームの様子）を後ろにする
        if (cmds) prompt = prompt + CommandRunner.promptAddendum(player) + GameInfo.commandList(player);
        boolean auto = GeminiConfig.MEMORY_AUTO.get();
        prompt = prompt + (!auto ? "" : memoryTool ? Memory.toolAddendum() : Memory.tagAddendum());
        // アドバイザー（Claude の時だけ）
        boolean advisor = !lite && useClaude() && !ClaudeClient.advisorModel().isEmpty();
        if (advisor) prompt = prompt + ClaudeClient.advisorAddendum();
        String dynamic = GameInfo.promptFor(player) + recordsPrompt(records) + Memory.promptFor(player);
        if (chat) {
            // チャットの @ai：ささやきではなく、返事は全員に見える
            String tell = "から /tell でささやかれています。";
            if (prompt.contains(tell)) {
                prompt = prompt.replace(tell, "からチャットで話しかけられています。あなたの返事はチャットに出て、サーバーの全員に見えます。");
            } else {
                prompt = "（今はチャットで話しかけられています。あなたの返事はチャットに出て、サーバーの全員に見えます。）\n" + prompt;
            }
        }
        if (lite) {
            prompt = Lite.prompt(player, liteCmds, auto).replaceFirst("」と話しています。\n", chat
                    ? "」とチャットで話しています。返事はサーバーの全員に見えます。\n"
                    : "」とささやき（/tell）で話しています。\n");
        }
        JsonArray decls = new JsonArray();
        if (!lite && memoryTool && auto) decls.add(Memory.declaration());
        if (!lite && cmds) decls.addAll(CommandRunner.declarations());
        if (!lite && Search.available(searchKey)) {
            decls.add(Search.declaration());
            prompt = prompt + Search.toolAddendum();
        }
        if (lite && !records.isEmpty()) {
            List<String> few = records.subList(Math.max(0, records.size() - 2), records.size());
            prompt = prompt.replaceFirst("\n【例】\n", java.util.regex.Matcher.quoteReplacement(
                    "\n【さっき実際に実行したこと】（もう終わっている。聞かれたら答える）\n" + String.join("\n", few) + "\n") + "\n【例】\n");
        }
        if (lite && Search.available(searchKey)) prompt = prompt.replaceFirst("\n【例】\n", java.util.regex.Matcher.quoteReplacement(Search.tagAddendum()) + "\n【例】\n");
        MinecraftServer server = player.getServer();
        UUID uuid = player.getUUID();
        String botName = GeminiConfig.BOT_NAME.get();
        final String systemPrompt = prompt;
        final String dynamicPart = lite ? "" : dynamic;
        final List<GeminiClient.Turn> history = turns;

        CompletableFuture<byte[]> shot = CompletableFuture.completedFuture(null);
        if (ReadSettings.isEnabled(player)) {
            if (CallAINetwork.clientHasMod(player)) {
                shot = ScreenshotService.request(player);
            } else {
                com.eeeeeeruki.callai.Compat.send(player, new net.minecraft.network.chat.TextComponent("画面を読み取るには、クライアントにもCall AIを入れてください（今回は文字だけで送ります）。")
                        .withStyle(ChatFormatting.YELLOW));
            }
        }

        // チャットに貼られた画像（minEcraft twEEk の画像・画像のリンク）
        if (s.seenImages.size() > 200) s.seenImages.clear();
        CompletableFuture<List<ChatImageLog.Picture>> chatPics = ChatImageLog.pick(message, s.seenImages);

        shot.thenCombine(chatPics, (image, pics) -> {
            List<byte[]> images = new ArrayList<>();
            StringBuilder note = new StringBuilder();
            int n = 0;
            if (image != null) {
                images.add(image);
                n++;
                note.append("\n").append(n).append("枚目: このプレイヤーがいま見ているMinecraftの画面");
            }
            for (ChatImageLog.Picture pic : pics) {
                images.add(pic.jpeg());
                Confirm.sawOutside(uuid);
                n++;
                note.append("\n").append(n).append("枚目: ").append(pic.note());
            }
            List<GeminiClient.Turn> t = history;
            if (!images.isEmpty()) {
                t = new ArrayList<>(history);
                t.set(t.size() - 1, new GeminiClient.Turn(true, message + "\n\n（添付の画像について）" + note));
            }
            JsonObject built = GeminiClient.buildBody(systemPrompt, t, images, GeminiConfig.THINKING_LEVEL.get(),
                    decls.isEmpty() ? null : decls);
            Backend.addDynamicSystem(built, dynamicPart);
            if (lite) Lite.mark(built);
            if (advisor) built.addProperty("_advisor", true);
            // Claude の時は、会話が長くなったら Claude が自分で要約する（純正の機能）
            if (Compact.enabled()) built.add("_compact", Compact.claudeEdit());
            return built;
        }).thenCompose(body -> {
            JsonObject backup = body.deepCopy();
            int[] counts = {0, 0};
            return converse(main, body, server, uuid, botName, cmds && !lite, counts, 0)
                    .thenCompose(reply -> lite ? liteSearch(main, body, reply, server, uuid, botName)
                            : CompletableFuture.completedFuture(reply))
                    .thenCompose(reply -> liteCmds ? liteRun(main, body, reply, server, uuid, botName, counts, liteRan)
                            : CompletableFuture.completedFuture(reply))
                    .exceptionallyCompose(err -> {
                        // メインが動かなかったらサブで（コマンドをもう実行していたら、二重に実行しないように止める）
                        if (sub == null || counts[0] > 0) return CompletableFuture.failedFuture(err);
                        CallAI.LOGGER.warn("Main AI failed ({}), using sub model {}", describe(err), sub.model());
                        notifySub(server, uuid, sub.model());
                        int[] subCounts = {0, 0};
                        return converse(sub, backup, server, uuid, botName, cmds && !lite, subCounts, 0)
                                .thenCompose(reply -> lite ? liteSearch(sub, backup, reply, server, uuid, botName)
                                        : CompletableFuture.completedFuture(reply))
                                .thenCompose(reply -> liteCmds ? liteRun(sub, backup, reply, server, uuid, botName, subCounts, liteRan)
                                        : CompletableFuture.completedFuture(reply));
                    });
        }).whenComplete((reply, err) -> server.execute(() -> {
            if (err != null) {
                CallAI.LOGGER.warn("AI request failed: {}", describe(err));
                callback.accept(null, describe(err));
                return;
            }
            String done;
            try {
                done = finish(player.getServer(), player.getUUID(), s, message, reply, lite, liteCmds && !liteRan[0], botName, main);
            } catch (Throwable t) {
                CallAI.LOGGER.error("[Call AI] 返事の処理で失敗しました", t);
                callback.accept(null, describe(t));
                return;
            }
            callback.accept(done, null);
        }));
    }

    /** 返事を整えて、会話に残します（サーバーのスレッドで） */
    private static String finish(MinecraftServer server, UUID uuid, Session s, String message, String reply, boolean lite, boolean runLite,
                                 String botName, Backend main) {
        ServerPlayer now = server.getPlayerList().getPlayer(uuid);
        String raw = lite ? Lite.afterReply(now, reply, runLite, botName) : reply;
        String text = cleanup(Console.SERVER.equals(uuid) ? Memory.takeTagsServer(server, raw, botName) : Memory.takeTags(now, raw, botName));
        if (text.isEmpty()) text = "（返事がありませんでした）";
        List<String> ran = CMD_LOG.remove(uuid);
        final String savedText = text;
        String compacted = Compact.takeCompacted(uuid);
        int input = Compact.takeInput(uuid);
        synchronized (s) {
            if (compacted != null && GeminiConfig.HISTORY_TURNS.get() > 0) {
                // Claude が会話を要約した：ここまでの会話を要約に置き換える
                s.summary = compacted;
                s.history.clear();
                s.generation++;
                CallAI.LOGGER.info("[Call AI] Claude の要約で会話を短くしました（{}字）", compacted.length());
            }
            s.history.addLast(new GeminiClient.Turn(true, message));
            s.history.addLast(new GeminiClient.Turn(false, savedText));
            int max = GeminiConfig.HISTORY_TURNS.get() * 2;
            while (s.history.size() > max) s.history.removeFirst();
            // 実行したことと結果は、返事の文とは別に残す（返事の文に混ぜると、AIが自分の作り話だと思ってしまうため）
            if (ran != null && !ran.isEmpty()) {
                // /ai do の時は、前に付けた説明の行を外して、頼まれたことだけを残す
                String asked = message.startsWith("次のことを、必要なコマンドを") && message.contains("\n")
                        ? message.substring(message.indexOf('\n') + 1) : message;
                asked = asked.replace("\n", " ").trim();
                if (asked.length() > 80) asked = asked.substring(0, 80) + "…";
                s.records.addLast("・「" + asked + "」と言われた時:\n  - " + String.join("\n  - ", ran));
                while (s.records.size() > KEEP_RECORDS) s.records.removeFirst();
            }
        }
        // Gemini・OpenAI互換の時（Claude が要約しなかった時も）は、長くなっていたら裏で要約する
        if (compacted == null) Compact.afterReply(s, main, input);
        return text;
    }

    /** 実行したコマンドと結果を、サーバーのログと会話の記録に残します */
    private static void logCommand(UUID uuid, String command, JsonObject result) {
        String cmd = command == null ? "" : command.trim();
        while (cmd.startsWith("/")) cmd = cmd.substring(1).trim();
        boolean ok = result.has("success") && result.get("success").getAsBoolean();
        String out = result.has("output") ? result.get("output").getAsString() : "";
        CallAI.LOGGER.info("[Call AI] AIに返したコマンドの結果: /{} → {}: {}", cmd, ok ? "成功" : "失敗",
                out.replace("\n", " / "));
        String shortOut = out.replace("\n", " / ");
        if (shortOut.length() > 300) shortOut = shortOut.substring(0, 300) + "…";
        CMD_LOG.computeIfAbsent(uuid, k -> java.util.Collections.synchronizedList(new ArrayList<>()))
                .add("/" + cmd + " → " + (ok ? "成功" : "失敗") + ": " + shortOut);
    }

    /**
     * かんたんモードの /ai do：返事の中のコマンドを実行して、その結果をAIに見せてから、もう一度答えてもらいます。
     * 実行した時は ran[0] を true にします（あとでコマンドをもう一度実行しないように）。
     */
    private static CompletableFuture<String> liteRun(Backend backend, JsonObject body, String reply, MinecraftServer server,
                                                     UUID uuid, String botName, int[] counts, boolean[] ran) {
        record Ran(String text, List<String> commands, List<JsonObject> results) {}
        boolean console = Console.SERVER.equals(uuid);
        return CompletableFuture.supplyAsync(() -> {
            ServerPlayer p = server.getPlayerList().getPlayer(uuid);
            if (p == null && !console) return (Lite.Parsed) null;
            Lite.Parsed parsed = Lite.parse(p, reply, botName);
            return parsed.commands().isEmpty() ? null : parsed;
        }, server).thenCompose(parsed -> {
            java.util.Map<Integer, String> toCheck = new java.util.HashMap<>();
            for (int i = 0; parsed != null && i < parsed.commands().size() && i < CommandRunner.maxCommands(console); i++) {
                toCheck.put(i, parsed.commands().get(i));
            }
            // 実行する前に、ほかの人に危なそうかを確かめる
            return Confirm.gate(server, uuid, toCheck, botName).thenApplyAsync(verdicts -> {
            ServerPlayer p = server.getPlayerList().getPlayer(uuid);
            if (parsed == null || (p == null && !console)) return (Ran) null;
            ran[0] = true;
            ChatTap.start(uuid);
            int max = CommandRunner.maxCommands(console);
            List<String> cmds = new ArrayList<>();
            List<JsonObject> results = new ArrayList<>();
            for (int i = 0; i < parsed.commands().size() && i < max; i++) {
                String c = parsed.commands().get(i);
                cmds.add(c);
                String verdict = verdicts.get(i);
                if (verdict == null || !verdict.isEmpty()) {
                    JsonObject no = new JsonObject();
                    no.addProperty("success", false);
                    no.addProperty("output", verdict == null ? "安全か確かめられなかったので、実行しませんでした。" : verdict);
                    results.add(no);
                    continue;
                }
                counts[0]++;
                results.add(console ? CommandRunner.runConsole(server, c, botName) : CommandRunner.run(p, c, botName));
            }
            return new Ran(parsed.text(), cmds, results);
            }, server);
        }).thenCompose(r -> {
            if (r == null) return CompletableFuture.completedFuture(reply);
            return waitLate(server, uuid, r.results()).thenCompose(results -> {
                StringBuilder sb = new StringBuilder("コマンドを実行した結果です。\n");
                List<String> failed = new ArrayList<>();
                for (int i = 0; i < r.commands().size(); i++) {
                    JsonObject res = results.get(i);
                    String c = r.commands().get(i);
                    while (c.startsWith("/")) c = c.substring(1).trim();
                    boolean ok = res.has("success") && res.get("success").getAsBoolean();
                    if (!ok) failed.add("/" + c);
                    logCommand(uuid, c, res);
                    sb.append("/").append(c).append(" → ").append(ok ? "成功" : "失敗").append(": ")
                            .append(res.has("output") ? res.get("output").getAsString() : "").append("\n");
                }
                sb.append("\nこの結果を見て、何をしたか（失敗した時はその理由）をプレイヤーに日本語で1〜2文で伝えてください。"
                        + "結果に数や座標などが出ていたら、それも伝えてください。コマンドは書かないでください。");
                // AIの返事が届かなかった時の返事（前と同じ）
                String fallback = r.text().isEmpty() ? (failed.size() < r.commands().size() ? "やっておきました。" : "") : r.text();
                if (!failed.isEmpty()) fallback = (fallback + "（うまくいかなかったコマンド: " + String.join(" ", failed) + "）").trim();
                final String fb = fallback;
                JsonArray contents = body.getAsJsonArray("contents");
                contents.add(turn("model", reply));
                contents.add(turn("user", sb.toString()));
                return converse(backend, body, server, uuid, botName, false, new int[]{0, 0}, 0)
                        .handle((r2, err) -> {
                            if (err != null) {
                                CallAI.LOGGER.warn("AI request after commands failed: {}", describe(err));
                                return fb;
                            }
                            return r2;
                        });
            });
        });
    }

    /** コマンドを実行したあと少し待って、あとから届いたメッセージも結果に足します */
    private static CompletableFuture<List<JsonObject>> waitLate(MinecraftServer server, UUID uuid, List<JsonObject> results) {
        boolean any = false;
        for (JsonObject r : results) any |= CommandRunner.pending(r);
        if (!any) {
            ChatTap.stop(uuid);
            return CompletableFuture.completedFuture(results);
        }
        return CompletableFuture.supplyAsync(() -> {
            for (JsonObject r : results) CommandRunner.addLate(r);
            List<String> tapped = ChatTap.stop(uuid);
            if (!tapped.isEmpty() && !results.isEmpty()) {
                JsonObject last = results.get(results.size() - 1);
                String out = last.has("output") ? last.get("output").getAsString() : "";
                if (out.startsWith("（メッセージは出ませんでした）")) out = "";
                out = (out + "\n（そのあとプレイヤーに届いたメッセージ）\n" + String.join("\n", tapped)).trim();
                if (out.length() > 2000) out = out.substring(0, 2000) + "…";
                last.addProperty("output", out);
            }
            return results;
        }, CompletableFuture.delayedExecutor(LATE_WAIT_MS, java.util.concurrent.TimeUnit.MILLISECONDS, server));
    }

    /** コマンドを実行してから、あとから届くメッセージを待つ時間 */
    private static final long LATE_WAIT_MS = 2000;

    private static String commandOf(GeminiClient.FunctionCall call) {
        return call.args().has("command") && call.args().get("command").isJsonPrimitive() ? call.args().get("command").getAsString() : "";
    }

    /** calls の index 番目が、この話しかけの中でもう頼まれたコマンドなら true（同じ回に2つある時は、1つ目だけ実行する） */
    private static boolean repeated(JsonArray contents, List<GeminiClient.FunctionCall> calls, int index) {
        String cmd = commandOf(calls.get(index));
        String want = normalizeCommand(cmd);
        int now = 0;
        for (int i = 0; i < calls.size(); i++) {
            if (!CommandRunner.TOOL_NAME.equals(calls.get(i).name()) || !normalizeCommand(commandOf(calls.get(i))).equals(want)) continue;
            if (i < index) return true;
            now++;
        }
        return timesAsked(contents, cmd) > now;
    }

    /** この話しかけの中で、同じコマンドが何回頼まれたか（今回の分も含む） */
    private static int timesAsked(JsonArray contents, String command) {
        String want = normalizeCommand(command);
        int n = 0;
        for (com.google.gson.JsonElement ce : contents) {
            if (!ce.isJsonObject() || !ce.getAsJsonObject().has("parts")) continue;
            for (com.google.gson.JsonElement pe : ce.getAsJsonObject().getAsJsonArray("parts")) {
                if (!pe.isJsonObject() || !pe.getAsJsonObject().has("functionCall")) continue;
                JsonObject fc = pe.getAsJsonObject().getAsJsonObject("functionCall");
                if (!fc.has("name") || !CommandRunner.TOOL_NAME.equals(fc.get("name").getAsString())) continue;
                JsonObject a = fc.has("args") && fc.get("args").isJsonObject() ? fc.getAsJsonObject("args") : new JsonObject();
                if (a.has("command") && normalizeCommand(a.get("command").getAsString()).equals(want)) n++;
            }
        }
        return n;
    }

    private static String normalizeCommand(String c) {
        String s = c == null ? "" : c.trim();
        while (s.startsWith("/")) s = s.substring(1).trim();
        return s.replaceAll("\\s+", " ").toLowerCase(java.util.Locale.ROOT);
    }

    /**
     * Geminiに送って、関数を呼びたいと言われたらコマンドを実行して結果を返す、を繰り返します。
     * 最後に文章の返事を返します。
     */
    private static CompletableFuture<String> converse(Backend backend, JsonObject body, MinecraftServer server, UUID uuid,
                                                      String botName, boolean cmds, int[] commandsRun, int round) {
        int timeout = GeminiConfig.TIMEOUT_SECONDS.get();
        CompletableFuture<JsonObject> sent = backend.call(body, timeout);
        return sent.thenCompose(candidate -> {
            Compact.note(uuid, candidate);
            Usage.add(uuid, candidate);
            if (candidate.has("_advised")) {
                logAction(uuid, "アドバイザーに相談 → " + candidate.get("_advised").getAsString());
                candidate.remove("_advised");
            }
            List<GeminiClient.FunctionCall> calls = GeminiClient.functionCalls(candidate);
            if (calls.isEmpty()) {
                return CompletableFuture.completedFuture(GeminiClient.requireText(candidate));
            }
            final boolean console = Console.SERVER.equals(uuid);
            if (round >= (console && Console.unlimited() ? MAX_TOOL_ROUNDS_CONSOLE : MAX_TOOL_ROUNDS)) {
                String t = GeminiClient.text(candidate);
                return CompletableFuture.completedFuture(t.isEmpty() ? "（コマンドを実行できる回数の上限に達したので、ここで止めました）" : t);
            }

            // Geminiの発言（関数呼び出し）はそのまま会話に足します（thoughtSignature も残すため）
            JsonArray contents = body.getAsJsonArray("contents");
            if (candidate.has("content")) contents.add(candidate.get("content"));

            // 検索は時間がかかるので、先に（サーバーのスレッドの外で）済ませておく
            java.util.Map<Integer, CompletableFuture<JsonObject>> searches = new java.util.HashMap<>();
            for (int i = 0; i < calls.size(); i++) {
                GeminiClient.FunctionCall call = calls.get(i);
                if (!Search.TOOL_NAME.equals(call.name())) continue;
                if (commandsRun[1] >= GeminiConfig.SEARCH_MAX_PER_MESSAGE.get()) {
                    JsonObject r = new JsonObject();
                    r.addProperty("success", false);
                    r.addProperty("output", "1回の話しかけで検索できる回数を超えたので、検索しませんでした。");
                    searches.put(i, CompletableFuture.completedFuture(r));
                    continue;
                }
                commandsRun[1]++;
                String q = call.args().has("query") ? call.args().get("query").getAsString() : "";
                notifySearch(server, uuid, q);
                Usage.search(uuid);
                Confirm.sawOutside(uuid);
                // あと何回調べられるかもAIに伝えて、見つからなかった時にすぐあきらめないようにする
                final int left = GeminiConfig.SEARCH_MAX_PER_MESSAGE.get() - commandsRun[1];
                searches.put(i, Search.run(q, searchKey(uuid)).thenApply(res -> {
                    JsonObject r = res.deepCopy();
                    String out = r.has("output") ? r.get("output").getAsString() : "";
                    boolean found = r.has("success") && r.get("success").getAsBoolean();
                    // 検索の文章は残さない（中に書かれた命令が、次の話しかけに残らないように）
                    logAction(uuid, "Web検索「" + q + "」 → " + (found ? "成功" : "失敗"));
                    if (!found) out += "\n\n（検索そのものが失敗しています。同じ理由で失敗するので、くり返さずに、調べられなかったことを伝えてください）";
                    else out += left > 0
                            ? "\n\n（この話しかけで、あと" + left + "回調べられます。目的のことが見つからなかったら、あきらめずに、言葉を変えたり、もっと具体的にしたり、英語にしたりして、もう一度調べてください）"
                            : "\n\n（この話しかけでは、もう調べられません。分かったことだけで答えてください）";
                    r.addProperty("output", out);
                    return r;
                }));
            }

            // 実行する前に、ほかの人に危なそうかを別のAIに確かめてもらう（危なそうなら本人の認証を待つ）
            java.util.Map<Integer, String> toCheck = new java.util.HashMap<>();
            for (int i = 0; cmds && i < calls.size(); i++) {
                if (CommandRunner.TOOL_NAME.equals(calls.get(i).name()) && !repeated(contents, calls, i)) toCheck.put(i, commandOf(calls.get(i)));
            }

            return CompletableFuture.allOf(searches.values().toArray(new CompletableFuture[0]))
                    .thenCompose(done -> Confirm.gate(server, uuid, toCheck, botName))
                    .thenCompose(verdicts -> CompletableFuture.supplyAsync(() -> {
                ServerPlayer p = server.getPlayerList().getPlayer(uuid);
                if (cmds && p != null) ChatTap.start(uuid);
                int max = CommandRunner.maxCommands(console);
                List<JsonObject> results = new ArrayList<>();
                for (int ci = 0; ci < calls.size(); ci++) {
                    GeminiClient.FunctionCall call = calls.get(ci);
                    JsonObject r;
                    if (searches.containsKey(ci)) {
                        r = searches.get(ci).join();
                    } else if (Memory.TOOL_NAME.equals(call.name())) {
                        if (console) {
                            r = Memory.runServer(server, call.args(), botName);
                        } else if (p != null) {
                            r = Memory.run(p, call.args(), botName);
                        } else {
                            r = new JsonObject();
                            r.addProperty("success", false);
                            r.addProperty("output", "プレイヤーがサーバーにいないので覚えられませんでした。");
                        }
                    } else if (!CommandRunner.TOOL_NAME.equals(call.name()) || !cmds) {
                        r = new JsonObject();
                        r.addProperty("success", false);
                        r.addProperty("output", "そのような関数はありません。");
                    } else if (p == null && !console) {
                        r = new JsonObject();
                        r.addProperty("success", false);
                        r.addProperty("output", "プレイヤーがサーバーにいないので実行できませんでした。");
                    } else if (commandsRun[0] >= max) {
                        r = new JsonObject();
                        r.addProperty("success", false);
                        r.addProperty("output", "1回の話しかけで実行できるコマンドの数（" + max + "個）を超えたので、実行しませんでした。");
                    } else {
                        String cmd = commandOf(call);
                        String verdict = verdicts.get(ci);
                        if (repeated(contents, calls, ci) && Confirm.wasDenied(uuid, cmd)) {
                            r = new JsonObject();
                            r.addProperty("success", false);
                            r.addProperty("output", Confirm.REFUSED);
                        } else if (repeated(contents, calls, ci)) {
                            // 同じコマンドを何度も実行しないように止める
                            r = new JsonObject();
                            r.addProperty("success", true);
                            r.addProperty("output", "このコマンドはもう実行済みなので、もう一度は実行しませんでした。"
                                    + "これ以上コマンドは使わずに、何をしたかをプレイヤーに短く伝えてください。");
                        } else if (verdict == null || !verdict.isEmpty()) {
                            r = new JsonObject();
                            r.addProperty("success", false);
                            r.addProperty("output", verdict == null ? "安全か確かめられなかったので、実行しませんでした。" : verdict);
                        } else {
                            commandsRun[0]++;
                            r = console ? CommandRunner.runConsole(server, cmd, botName) : CommandRunner.run(p, cmd, botName);
                        }
                    }
                    results.add(r);
                }
                return results;
            }, server)).thenCompose(results0 -> waitLate(server, uuid, results0)).thenCompose(results -> {
                for (int ci = 0; ci < calls.size(); ci++) {
                    GeminiClient.FunctionCall call = calls.get(ci);
                    if (!CommandRunner.TOOL_NAME.equals(call.name())) continue;
                    String cmd = call.args().has("command") ? call.args().get("command").getAsString() : "";
                    logCommand(uuid, cmd, results.get(ci));
                }
                contents.add(GeminiClient.functionResponses(calls, results));
                return converse(backend, body, server, uuid, botName, cmds, commandsRun, round + 1);
            });
        });
    }

    private static void deliver(MinecraftServer server, UUID uuid, Session s, String botName, String reply, String usage) {
        synchronized (s) {
            s.busy = false;
        }
        ServerPlayer p = server.getPlayerList().getPlayer(uuid);
        if (p == null) return;
        MentionBridge.setStatus(p, botName, MentionBridge.IDLE);
        com.eeeeeeruki.callai.Compat.send(p, new net.minecraft.network.chat.TranslatableComponent("commands.message.display.incoming",
                        new net.minecraft.network.chat.TextComponent(botName), new net.minecraft.network.chat.TextComponent(reply))
                .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        if (!usage.isEmpty()) com.eeeeeeruki.callai.Compat.send(p, new net.minecraft.network.chat.TextComponent(usage).withStyle(ChatFormatting.DARK_GRAY));
    }

    public static void reset(UUID uuid) {
        Session s = SESSIONS.get(uuid);
        if (s != null) {
            synchronized (s) {
                s.history.clear();
                s.records.clear();
                s.generation++;
                s.summary = null;
            }
        }
    }

    /** /ai compact：このプレイヤーの会話を今すぐ要約します。終わったらプレイヤーに知らせます */
    public static void compactNow(ServerPlayer player) {
        MinecraftServer server = player.getServer();
        UUID uuid = player.getUUID();
        Session s = SESSIONS.get(uuid);
        if (s == null || GeminiConfig.HISTORY_TURNS.get() <= 0) {
            notice(server, uuid, "要約できる会話がありません。");
            return;
        }
        notice(server, uuid, "会話を要約しています…");
        Compact.run(s, Backend.main(player), 0).whenComplete((summary, err) -> {
            if (err != null) notice(server, uuid, "要約できませんでした: " + describe(err));
            else if (summary == null) notice(server, uuid, "要約できる会話がありません。");
            else notice(server, uuid, "会話を要約しました（" + summary.length() + "字）。これまでの会話は、この要約として覚えています。");
        });
    }

    private static void notice(MinecraftServer server, UUID uuid, String msg) {
        server.execute(() -> {
            if (Console.SERVER.equals(uuid)) {
                Console.say(server, "[" + GeminiConfig.BOT_NAME.get() + "] " + msg);
                return;
            }
            ServerPlayer p = server.getPlayerList().getPlayer(uuid);
            if (p != null) {
                com.eeeeeeruki.callai.Compat.send(p, new net.minecraft.network.chat.TextComponent(msg).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
            }
        });
    }

    public static void forget(UUID uuid) {
        SESSIONS.remove(uuid);
        SEARCH_KEYS.remove(uuid);
        Confirm.forget(uuid);
        Usage.forget(uuid);
    }

    public static void clearAll() {
        Confirm.clear();
        Usage.clear();
        SESSIONS.clear();
        SEARCH_KEYS.clear();
        CMD_LOG.clear();
        CONSOLE_LAST.clear();
    }

    private static String cleanup(String text) {
        String t = text.replace("\r", "");
        int note = t.indexOf(RAN_NOTE.substring(0, 12));
        if (note >= 0) t = t.substring(0, note);
        t = t
                .replace("**", "")
                .replaceAll("\n{3,}", "\n\n")
                .trim();
        int max = GeminiConfig.MAX_REPLY_CHARS.get();
        if (t.length() > max) t = t.substring(0, max) + "…";
        return t;
    }

    private static String describe(Throwable err) {
        Throwable t = GeminiClient.unwrap(err);
        if (t instanceof GeminiClient.GeminiException) return t.getMessage();
        if (t instanceof java.net.http.HttpTimeoutException || t instanceof TimeoutException) {
            return "時間切れになりました（" + GeminiConfig.TIMEOUT_SECONDS.get()
                    + "秒）。考える時間が長いモデルは、OPの方に /ai timeout で待ち時間を延ばすか、/ai thinking low で考える量を減らしてもらってください";
        }
        if (t instanceof java.net.ConnectException) {
            return useOpenAI() ? "AIのサーバー（" + GeminiConfig.OPENAI_BASE_URL.get() + "）につながりませんでした" : "AIにつながりませんでした";
        }
        return t.getClass().getSimpleName() + (t.getMessage() != null ? ": " + t.getMessage() : "");
    }
}
