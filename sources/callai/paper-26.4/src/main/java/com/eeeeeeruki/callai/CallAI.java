package com.eeeeeeruki.callai;

import com.eeeeeeruki.callai.network.CallAINetwork;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import org.slf4j.Logger;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class CallAI extends org.bukkit.plugin.java.JavaPlugin implements org.bukkit.event.Listener {
    public static final String MOD_ID = "callai";
    public static final Logger LOGGER = org.slf4j.LoggerFactory.getLogger("CallAI");

    private static CallAI instance;
    /** /ai の中身（バニラと同じ書き方の Brigadier の木） */
    private static final CommandDispatcher<CommandSourceStack> DISPATCHER = new CommandDispatcher<>();

    /** /tell @ai ～ / /msg @ai ～ / /w @ai ～ を拾う */
    private static final Pattern TELL_AI = Pattern.compile(
            "^(?:minecraft:)?(?:tell|msg|w)\\s+@ai(?:\\s+(.*))?$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    /** チャットの @ai */
    private static final Pattern CHAT_AI = Pattern.compile("(?i)(?<![a-z0-9_])@ai(?![a-z0-9_])");

    public static CallAI instance() {
        return instance;
    }

    @Override
    public void onEnable() {
        instance = this;
        KeyLogFilter.install();
        getDataFolder().mkdirs();
        ModConfigSpec spec = GeminiConfig.SPEC; // 設定の項目を作る
        ModConfigSpec.load(new java.io.File(getDataFolder(), "config.yml"));
        buildCommands();
        getServer().getPluginManager().registerEvents(this, this);
        getLifecycleManager().registerEventHandler(io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents.COMMANDS, event ->
                event.registrar().register(rootNode(), "AIと話したり、Call AI を設定したりします", List.of("callai")));
        // 設定ファイルに残っているAPIキーを暗号化する
        GeminiConfig.encryptKeys();
        GeminiConfig.upgradeDefaults();
        KeyStore.migrate(MinecraftServer.get());
        LOGGER.info("Call AI {} を読み込みました", getPluginMeta().getVersion());
    }

    @Override
    public void onDisable() {
        ChatImageLog.clear();
        GeminiChat.clearAll();
        KeyStore.unload();
        ReadSettings.unload();
        Reactions.unload();
        Memory.unload();
    }

    // ------------------------------------------------------------------
    // Paper の /ai に、自前の Brigadier の木をつなぐ
    // ------------------------------------------------------------------

    private static com.mojang.brigadier.tree.LiteralCommandNode<io.papermc.paper.command.brigadier.CommandSourceStack> rootNode() {
        return io.papermc.paper.command.brigadier.Commands.literal("ai")
                .executes(ctx -> dispatch(ctx.getSource().getSender(), ""))
                .then(io.papermc.paper.command.brigadier.Commands.argument("args", StringArgumentType.greedyString())
                        .suggests((ctx, builder) -> suggest(ctx.getSource().getSender(), builder))
                        .executes(ctx -> dispatch(ctx.getSource().getSender(), StringArgumentType.getString(ctx, "args"))))
                .build();
    }

    private static int dispatch(org.bukkit.command.CommandSender sender, String args) {
        CommandSourceStack src = new CommandSourceStack(sender);
        String input = args.isBlank() ? "ai" : "ai " + args;
        try {
            return DISPATCHER.execute(input, src);
        } catch (CommandSyntaxException e) {
            src.sendFailure(Component.literal(e.getMessage()));
            return 0;
        } catch (Exception e) {
            LOGGER.warn("[Call AI] /{} でエラー: {}", input, e.toString());
            src.sendFailure(Component.literal("エラー: " + e));
            return 0;
        }
    }

    private static java.util.concurrent.CompletableFuture<com.mojang.brigadier.suggestion.Suggestions> suggest(
            org.bukkit.command.CommandSender sender, com.mojang.brigadier.suggestion.SuggestionsBuilder builder) {
        CommandSourceStack src = new CommandSourceStack(sender);
        String input = "ai " + builder.getRemaining();
        int base = builder.getStart() - 3;
        return DISPATCHER.getCompletionSuggestions(DISPATCHER.parse(input, src)).thenApply(sug -> {
            com.mojang.brigadier.suggestion.SuggestionsBuilder b2 = builder.createOffset(base + sug.getRange().getStart());
            for (com.mojang.brigadier.suggestion.Suggestion s : sug.getList()) b2.suggest(s.getText(), s.getTooltip());
            return b2.build();
        });
    }

    // ------------------------------------------------------------------
    // イベント
    // ------------------------------------------------------------------

    /** プレイヤーの /tell @ai */
    @org.bukkit.event.EventHandler(priority = org.bukkit.event.EventPriority.LOWEST, ignoreCancelled = true)
    public void onPlayerCommand(org.bukkit.event.player.PlayerCommandPreprocessEvent event) {
        String input = event.getMessage().trim();
        if (input.startsWith("/")) input = input.substring(1);
        Matcher m = TELL_AI.matcher(input);
        if (!m.matches()) return;
        event.setCancelled(true);
        ServerPlayer player = ServerPlayer.of(event.getPlayer());
        String message = m.group(1) == null ? "" : m.group(1).trim();
        if (message.isEmpty()) {
            player.sendSystemMessage(Component.literal("使い方: /tell @ai <メッセージ>").withStyle(ChatFormatting.YELLOW));
            return;
        }
        GeminiChat.talk(player, message);
    }

    /** コンソール・コマンドブロックの /tell @ai */
    @org.bukkit.event.EventHandler(priority = org.bukkit.event.EventPriority.LOWEST, ignoreCancelled = true)
    public void onServerCommand(org.bukkit.event.server.ServerCommandEvent event) {
        String input = event.getCommand().trim();
        if (input.startsWith("/")) input = input.substring(1);
        Matcher m = TELL_AI.matcher(input);
        if (!m.matches()) return;
        event.setCancelled(true);
        String msg = m.group(1) == null ? "" : m.group(1).trim();
        if (!msg.isEmpty()) GeminiChat.askConsole(new CommandSourceStack(event.getSender()), msg);
    }

    /** チャットの @ai（チャットに貼られた画像のリンクも覚える） */
    @org.bukkit.event.EventHandler(priority = org.bukkit.event.EventPriority.MONITOR, ignoreCancelled = true)
    public void onChat(io.papermc.paper.event.player.AsyncChatEvent event) {
        String raw = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(event.originalMessage());
        org.bukkit.entity.Player bp = event.getPlayer();
        org.bukkit.Bukkit.getScheduler().runTask(this, () -> {
            ServerPlayer p = ServerPlayer.of(bp);
            if (p == null || !bp.isOnline()) return;
            ChatImageLog.onChat(p, raw);
            if (CHAT_AI.matcher(raw).find()) chatAsk(p, raw);
        });
    }

    /** チャットの @ai に、チャットで返事する */
    private void chatAsk(ServerPlayer player, String raw) {
        String bot = GeminiConfig.BOT_NAME.get();
        String name = player.getGameProfile().getName();
        String quoted = raw.length() > 20 ? raw.substring(0, 20) + "…" : raw;
        GeminiChat.askPublic(player, raw, (reply, err) -> MinecraftServer.get().execute(() -> {
            if (err != null) {
                ServerPlayer now = MinecraftServer.get().getPlayerList().getPlayer(player.getUUID());
                if (now != null) now.sendSystemMessage(Component.literal("AIから返事をもらえませんでした: " + err).withStyle(ChatFormatting.RED));
                return;
            }
            if (reply == null || reply.isBlank()) return;
            long delay = GeminiChat.replyDelayMs(reply);
            Runnable send = () -> MinecraftServer.get().getPlayerList().broadcastSystemMessage(
                    Component.literal("<" + bot + "> ")
                            .append(Component.literal("↪" + name + "「" + quoted + "」 ").withStyle(ChatFormatting.GRAY))
                            .append(Component.literal(reply)), false);
            if (delay <= 0) send.run();
            else org.bukkit.Bukkit.getScheduler().runTaskLater(this, send, Math.max(1L, delay / 50L));
        }));
    }

    @org.bukkit.event.EventHandler
    public void onAdvancement(org.bukkit.event.player.PlayerAdvancementDoneEvent event) {
        io.papermc.paper.advancement.AdvancementDisplay d = event.getAdvancement().getDisplay();
        if (d == null || !d.doesAnnounceToChat()) return;
        var plain = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText();
        Reactions.onAdvancement(ServerPlayer.of(event.getPlayer()), d.frame().name().toLowerCase(java.util.Locale.ROOT),
                plain.serialize(d.title()), plain.serialize(d.description()));
    }

    @org.bukkit.event.EventHandler(priority = org.bukkit.event.EventPriority.MONITOR)
    public void onDeath(org.bukkit.event.entity.PlayerDeathEvent event) {
        net.kyori.adventure.text.Component msg = event.deathMessage();
        String text = msg == null ? event.getPlayer().getName() + "が死んだ"
                : net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(
                        net.kyori.adventure.translation.GlobalTranslator.render(msg, java.util.Locale.JAPAN));
        Reactions.onDeath(ServerPlayer.of(event.getPlayer()), text);
    }

    @org.bukkit.event.EventHandler
    public void onJoin(org.bukkit.event.player.PlayerJoinEvent event) {
        KeyStore.updateName(ServerPlayer.of(event.getPlayer()));
    }

    @org.bukkit.event.EventHandler
    public void onQuit(org.bukkit.event.player.PlayerQuitEvent event) {
        GeminiChat.forget(event.getPlayer().getUniqueId());
    }

    // ------------------------------------------------------------------
    // /ai の中身
    // ------------------------------------------------------------------

    private static void buildCommands() {
        CommandDispatcher<CommandSourceStack> d = DISPATCHER;
        d.register(Commands.literal("ai")
                // 誰でも: 自分の会話をリセット
                .then(Commands.literal("reset")
                        .executes(ctx -> {
                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                            GeminiChat.reset(p.getUUID());
                            ctx.getSource().sendSuccess(() -> Component.literal("AIとの会話をリセットしました。"), false);
                            return 1;
                        }))
                // 誰でも: 状態を見る
                .then(Commands.literal("status")
                        .executes(CallAI::status))
                // 誰でも: Geminiにコマンドでやってもらう
                .then(Commands.literal("do")
                        .then(Commands.argument("instruction", StringArgumentType.greedyString())
                                .executes(ctx -> {
                                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                                    String text = StringArgumentType.getString(ctx, "instruction").trim();
                                    if (text.isEmpty()) {
                                        ctx.getSource().sendFailure(Component.literal("使い方: /ai do <やってほしいこと>"));
                                        return 0;
                                    }
                                    GeminiChat.doTask(p, text);
                                    return 1;
                                })))
                // コマンドの実行の設定（見るのは誰でも、変えるのはOP）
                .then(Commands.literal("commands")
                        .executes(CallAI::commandsStatus)
                        .then(Commands.literal("mode")
                                .requires(s -> s.hasPermission(2))
                                .then(commandMode("all"))
                                .then(commandMode("do"))
                                .then(commandMode("off")))
                        .then(Commands.literal("level")
                                .requires(s -> s.hasPermission(2))
                                .then(Commands.argument("level", IntegerArgumentType.integer(0, 4))
                                        .executes(ctx -> {
                                            int level = IntegerArgumentType.getInteger(ctx, "level");
                                            GeminiConfig.COMMAND_MAX_LEVEL.set(level);
                                            GeminiConfig.COMMAND_MAX_LEVEL.save();
                                            ctx.getSource().sendSuccess(() -> Component.literal(
                                                    "AIがコマンドを実行するときの権限レベルの上限を " + level
                                                            + " にしました。話しかけた人の権限がこれより低い時は、その人の権限で実行します。"), true);
                                            return 1;
                                        })))
                        .then(Commands.literal("block")
                                .requires(s -> s.hasPermission(2))
                                .then(Commands.argument("name", StringArgumentType.word())
                                        .suggests((ctx, b) -> SharedSuggestionProvider.suggest(
                                                org.bukkit.Bukkit.getCommandMap().getKnownCommands().keySet()
                                                        .stream().filter(n -> !n.contains(":")).sorted().toList(), b))
                                        .executes(ctx -> {
                                            String name = StringArgumentType.getString(ctx, "name");
                                            boolean added = CommandRunner.block(name);
                                            ctx.getSource().sendSuccess(() -> Component.literal(added
                                                    ? "/" + name + " をAIに実行させないようにしました。"
                                                    : "/" + name + " はもう禁止されています。"), true);
                                            return 1;
                                        })))
                        .then(Commands.literal("unblock")
                                .requires(s -> s.hasPermission(2))
                                .then(Commands.argument("name", StringArgumentType.word())
                                        .suggests((ctx, b) -> SharedSuggestionProvider.suggest(CommandRunner.blocked(), b))
                                        .executes(ctx -> {
                                            String name = StringArgumentType.getString(ctx, "name");
                                            boolean removed = CommandRunner.unblock(name);
                                            if (!removed) {
                                                ctx.getSource().sendFailure(Component.literal("/" + name + " は禁止リストに入っていません。"));
                                                return 0;
                                            }
                                            ctx.getSource().sendSuccess(() -> Component.literal(
                                                    "/" + name + " をAIが実行できるようにしました。"), true);
                                            return 1;
                                        }))))
                // OP: デフォルトのキー（自分のキーが無い人が使う）
                .then(Commands.literal("default_key")
                        .requires(s -> s.hasPermission(2))
                        .then(Commands.literal("set")
                                .then(Commands.argument("apiKey", StringArgumentType.word())
                                        .executes(ctx -> {
                                            String key = StringArgumentType.getString(ctx, "apiKey").trim();
                                            KeyStore.setDefaultKey(key);
                                            ctx.getSource().sendSuccess(() -> Component.literal(
                                                    "デフォルトのキーを設定しました（" + mask(key) + "）。自分でキーを設定していない人は、このキーでAIと話します。")
                                                    .withStyle(ChatFormatting.GREEN), false);
                                            return 1;
                                        })))
                        .then(Commands.literal("clear")
                                .executes(ctx -> {
                                    KeyStore.setDefaultKey("");
                                    ctx.getSource().sendSuccess(() -> Component.literal("デフォルトのキーを削除しました。"), false);
                                    return 1;
                                })))
                // 誰でも: APIキー（自分のキー・人に貸す・人のキーを借りる）。OP はサーバーのキーも
                .then(Commands.literal("key")
                        .executes(CallAI::keyStatus)
                        .then(Commands.literal("set")
                                .then(Commands.argument("apiKey", StringArgumentType.word())
                                        .executes(ctx -> setKey(ctx, "gemini", null))
                                        .then(Commands.literal("public").executes(ctx -> setKey(ctx, "gemini", true)))
                                        .then(Commands.literal("private").executes(ctx -> setKey(ctx, "gemini", false))))
                                .then(Commands.literal("gemini")
                                        .then(Commands.argument("apiKey", StringArgumentType.word())
                                                .executes(ctx -> setKey(ctx, "gemini", null))
                                                .then(Commands.literal("public").executes(ctx -> setKey(ctx, "gemini", true)))
                                                .then(Commands.literal("private").executes(ctx -> setKey(ctx, "gemini", false)))))
                                .then(Commands.literal("claude")
                                        .then(Commands.argument("apiKey", StringArgumentType.word())
                                                .executes(ctx -> setKey(ctx, "claude", null))
                                                .then(Commands.literal("public").executes(ctx -> setKey(ctx, "claude", true)))
                                                .then(Commands.literal("private").executes(ctx -> setKey(ctx, "claude", false)))))
                                .then(Commands.literal("openai")
                                        .then(Commands.argument("apiKey", StringArgumentType.word())
                                                .executes(ctx -> setKey(ctx, "openai", null))
                                                .then(Commands.literal("public").executes(ctx -> setKey(ctx, "openai", true)))
                                                .then(Commands.literal("private").executes(ctx -> setKey(ctx, "openai", false)))))
                                .then(Commands.literal("search")
                                        .then(Commands.argument("apiKey", StringArgumentType.word())
                                                .executes(ctx -> setKey(ctx, "search", null))
                                                .then(Commands.literal("public").executes(ctx -> setKey(ctx, "search", true)))
                                                .then(Commands.literal("private").executes(ctx -> setKey(ctx, "search", false))))))
                        .then(Commands.literal("clear")
                                .executes(ctx -> {
                                    KeyStore.clearAllOwnKeys(ctx.getSource().getPlayerOrException());
                                    ctx.getSource().sendSuccess(() -> Component.literal("あなたのキーを全部削除しました。"), false);
                                    return 1;
                                })
                                .then(Commands.literal("gemini").executes(ctx -> {
                                    KeyStore.clearOwnKey(ctx.getSource().getPlayerOrException(), "gemini");
                                    ctx.getSource().sendSuccess(() -> Component.literal("あなたの" + KeyStore.kindName("gemini") + "のキーを削除しました。"), false);
                                    return 1;
                                }))
                                .then(Commands.literal("claude").executes(ctx -> {
                                    KeyStore.clearOwnKey(ctx.getSource().getPlayerOrException(), "claude");
                                    ctx.getSource().sendSuccess(() -> Component.literal("あなたの" + KeyStore.kindName("claude") + "のキーを削除しました。"), false);
                                    return 1;
                                }))
                                .then(Commands.literal("openai").executes(ctx -> {
                                    KeyStore.clearOwnKey(ctx.getSource().getPlayerOrException(), "openai");
                                    ctx.getSource().sendSuccess(() -> Component.literal("あなたの" + KeyStore.kindName("openai") + "のキーを削除しました。"), false);
                                    return 1;
                                }))
                                .then(Commands.literal("search").executes(ctx -> {
                                    KeyStore.clearOwnKey(ctx.getSource().getPlayerOrException(), "search");
                                    ctx.getSource().sendSuccess(() -> Component.literal("あなたの" + KeyStore.kindName("search") + "のキーを削除しました。"), false);
                                    return 1;
                                })))
                        .then(Commands.literal("share")
                                .then(Commands.literal("true").executes(ctx -> {
                                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                                    KeyStore.setPublic(p, true);
                                    ctx.getSource().sendSuccess(() -> Component.literal("あなたのキーを、みんなに貸すようにしました（/ai key use " + p.getGameProfile().getName() + " で借りられます）。"), false);
                                    return 1;
                                }))
                                .then(Commands.literal("false").executes(ctx -> {
                                    KeyStore.setPublic(ctx.getSource().getPlayerOrException(), false);
                                    ctx.getSource().sendSuccess(() -> Component.literal("あなたのキーを、自分だけで使うようにしました。"), false);
                                    return 1;
                                })))
                        .then(Commands.literal("list")
                                .executes(ctx -> {
                                    List<String> names = KeyStore.lenderInfo(ctx.getSource().getServer());
                                    String msg = names.isEmpty()
                                            ? "借りられるキーはまだありません。"
                                            : "借りられるキー（/ai key use <名前>）: " + String.join("、", names);
                                    ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
                                    return 1;
                                }))
                        .then(Commands.literal("use")
                                .executes(ctx -> {
                                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                                    KeyStore.stopUsing(p);
                                    ctx.getSource().sendSuccess(() -> Component.literal("キーを借りるのをやめました。自分のキー（無ければサーバーのキー）を使います。"), false);
                                    return 1;
                                })
                                .then(Commands.argument("name", StringArgumentType.word())
                                        .suggests((ctx, b) -> SharedSuggestionProvider.suggest(KeyStore.lenders(ctx.getSource().getServer()), b))
                                        .executes(ctx -> {
                                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                                            String name = StringArgumentType.getString(ctx, "name");
                                            String lender = KeyStore.use(p, name);
                                            if (lender == null) {
                                                ctx.getSource().sendFailure(Component.literal(name + " さんの借りられるキーが見つかりません。/ai key list で確認できます。"));
                                                return 0;
                                            }
                                            ctx.getSource().sendSuccess(() -> Component.literal(lender + "さんのキーを借りました。" + lender + "さんが持っている種類のキーは、" + lender + "さんのキーで話します。やめる時は /ai key use です。"), false);
                                            return 1;
                                        })))
                        .then(Commands.literal("server")
                                .requires(s -> s.hasPermission(2))
                                .then(Commands.literal("gemini")
                                        .then(Commands.argument("apiKey", StringArgumentType.word())
                                                .executes(ctx -> setServerKey(ctx, "gemini"))))
                                .then(Commands.literal("claude")
                                        .then(Commands.argument("apiKey", StringArgumentType.word())
                                                .executes(ctx -> setServerKey(ctx, "claude"))))
                                .then(Commands.literal("openai")
                                        .then(Commands.argument("apiKey", StringArgumentType.word())
                                                .executes(ctx -> setServerKey(ctx, "openai"))))
                                .then(Commands.literal("search")
                                        .then(Commands.argument("apiKey", StringArgumentType.word())
                                                .executes(ctx -> setServerKey(ctx, "search"))))
                                .then(Commands.literal("sub")
                                        .then(Commands.argument("apiKey", StringArgumentType.word())
                                                .executes(ctx -> setServerKey(ctx, "sub"))))))
                // OP: 返事を待つ最大秒数
                .then(Commands.literal("timeout")
                        .requires(s -> s.hasPermission(2))
                        .executes(ctx -> {
                            ctx.getSource().sendSuccess(() -> Component.literal(
                                    "返事を待つ最大秒数: " + GeminiConfig.TIMEOUT_SECONDS.get() + "秒（/ai timeout <5〜600> で変えられます）"), false);
                            return 1;
                        })
                        .then(Commands.argument("seconds", IntegerArgumentType.integer(5, 600))
                                .executes(ctx -> {
                                    int sec = IntegerArgumentType.getInteger(ctx, "seconds");
                                    GeminiConfig.TIMEOUT_SECONDS.set(sec);
                                    GeminiConfig.TIMEOUT_SECONDS.save();
                                    ctx.getSource().sendSuccess(() -> Component.literal("返事を待つ最大秒数を " + sec + "秒にしました。"), false);
                                    return 1;
                                })))
                // OP: 考える量
                .then(Commands.literal("thinking")
                        .requires(s -> s.hasPermission(2))
                        .executes(ctx -> {
                            ctx.getSource().sendSuccess(() -> Component.literal(
                                    "考える量: " + GeminiConfig.THINKING_LEVEL.get() + "（/ai thinking <default|minimal|low|medium|high> で変えられます）"), false);
                            return 1;
                        })
                        .then(thinkingLevel("default"))
                        .then(thinkingLevel("minimal"))
                        .then(thinkingLevel("low"))
                        .then(thinkingLevel("medium"))
                        .then(thinkingLevel("high")))
                // OP: モデル変更
                .then(Commands.literal("model")
                        .requires(s -> s.hasPermission(2))
                        .then(Commands.argument("name", StringArgumentType.greedyString())
                                .suggests((ctx, b) -> SharedSuggestionProvider.suggest(ModelList.suggestions(ctx.getSource()), b))
                                .executes(ctx -> {
                                    boolean openai = GeminiChat.useOpenAI();
                                    boolean claude = GeminiChat.useClaude();
                                    String name = ModelList.normalize(StringArgumentType.getString(ctx, "name"), openai);
                                    if (claude) {
                                        GeminiConfig.CLAUDE_MODEL.set(name);
                                        GeminiConfig.CLAUDE_MODEL.save();
                                    } else if (openai) {
                                        GeminiConfig.OPENAI_MODEL.set(name);
                                        GeminiConfig.OPENAI_MODEL.save();
                                    } else {
                                        GeminiConfig.MODEL.set(name);
                                        GeminiConfig.MODEL.save();
                                    }
                                    ctx.getSource().sendSuccess(() -> Component.literal((claude ? "Claudeの" : openai ? "OpenAI互換APIの" : "Geminiの")
                                            + "モデルを " + name + " に変更しました。"), false);
                                    return 1;
                                })))
                // 進捗・死亡への反応
                .then(Reactions.command())
                // 覚えていること
                .then(Memory.command())
                // チャットに貼られた画像を何分前までAIに見せるか（見るのは誰でも、変えるのはOP）
                .then(Commands.literal("chatimages")
                        .executes(ctx -> {
                            int m = GeminiConfig.CHAT_IMAGE_MINUTES.get();
                            String tw = ChatImageLog.tweakLinked() ? "minEcraft twEEk の画像と画像のリンク" : "画像のリンク（minEcraft twEEk 1.16.1 以降を入れるとファイルの画像も）";
                            ctx.getSource().sendSuccess(() -> Component.literal(m <= 0
                                    ? "チャットに貼られた画像はAIに見せていません（OPは /ai chatimages <分> で変えられます）"
                                    : "チャットに貼られた" + tw + "を、" + m + "分前のものまでAIに見せます（OPは /ai chatimages <0〜60> で変えられます。0で見せない）"), false);
                            return 1;
                        })
                        .then(Commands.argument("minutes", IntegerArgumentType.integer(0, 60))
                                .requires(src -> src.hasPermission(2))
                                .executes(ctx -> {
                                    int m = IntegerArgumentType.getInteger(ctx, "minutes");
                                    GeminiConfig.CHAT_IMAGE_MINUTES.set(m);
                                    GeminiConfig.CHAT_IMAGE_MINUTES.save();
                                    ctx.getSource().sendSuccess(() -> Component.literal(m <= 0
                                            ? "チャットに貼られた画像をAIに見せないようにしました。"
                                            : "チャットに貼られた画像を、" + m + "分前のものまでAIに見せるようにしました。"), false);
                                    return 1;
                                })))
                // クールダウン（見るのは誰でも、変えるのはOP）
                .then(Commands.literal("cooldown")
                        .executes(ctx -> {
                            ctx.getSource().sendSuccess(() -> Component.literal("AIのクールダウン（プレイヤーごと）/ tell: "
                                    + GeminiConfig.COOLDOWN_TELL.get() + "秒 / チャット: " + GeminiConfig.COOLDOWN_CHAT.get()
                                    + "秒 / コンソール: " + GeminiConfig.COOLDOWN_CONSOLE.get() + "秒（OPは /ai cooldown <tell|chat|console> <秒> で変えられます）"), false);
                            return 1;
                        })
                        .then(cooldown("tell", GeminiConfig.COOLDOWN_TELL, "/tell @ai"))
                        .then(cooldown("chat", GeminiConfig.COOLDOWN_CHAT, "チャットの @ai"))
                        .then(cooldown("console", GeminiConfig.COOLDOWN_CONSOLE, "コンソール・コマンドブロックからの呼びかけ")))
                // OP: チャットに出るAIの名前
                .then(Commands.literal("name")
                        .requires(s -> s.hasPermission(2))
                        .executes(ctx -> {
                            ctx.getSource().sendSuccess(() -> Component.literal("AIの名前: " + GeminiConfig.BOT_NAME.get()
                                    + "（/ai name <名前> で変えられます）"), false);
                            return 1;
                        })
                        .then(Commands.argument("name", StringArgumentType.greedyString())
                                .executes(ctx -> {
                                    String name = StringArgumentType.getString(ctx, "name").trim();
                                    if (name.isEmpty() || name.length() > 32) {
                                        ctx.getSource().sendFailure(Component.literal("名前は1〜32文字にしてください。"));
                                        return 0;
                                    }
                                    GeminiConfig.BOT_NAME.set(name);
                                    GeminiConfig.BOT_NAME.save();
                                    ctx.getSource().sendSuccess(() -> Component.literal("AIの名前を「" + name
                                            + "」にしました。ささやきやチャットにこの名前で出ます。").withStyle(ChatFormatting.GREEN), true);
                                    return 1;
                                })))
                // OP: Web検索（Tavily）
                .then(Commands.literal("search")
                        .requires(s -> s.hasPermission(2))
                        .executes(ctx -> {
                            String k = Secrets.dec(GeminiConfig.TAVILY_API_KEY.get()).trim();
                            ctx.getSource().sendSuccess(() -> Component.literal("Web検索（Tavily）: "
                                    + (GeminiConfig.SEARCH_ENABLED.get() ? "オン" : "オフ")
                                    + " / キー: " + (k.isEmpty() ? "なし" : mask(k))
                                    + " / 1回の結果: " + GeminiConfig.SEARCH_MAX_RESULTS.get() + "件"
                                    + " / 頻度: " + GeminiConfig.SEARCH_FREQUENCY.get()
                                    + " / 1回の話しかけで検索できる回数: " + GeminiConfig.SEARCH_MAX_PER_MESSAGE.get() + "回"
                                    + (Search.available() ? "" : "（今は使えません）")), false);
                            return 1;
                        })
                        .then(Commands.literal("on").executes(ctx -> {
                            GeminiConfig.SEARCH_ENABLED.set(true);
                            GeminiConfig.SEARCH_ENABLED.save();
                            ctx.getSource().sendSuccess(() -> Component.literal(Secrets.dec(GeminiConfig.TAVILY_API_KEY.get()).isBlank()
                                    ? "Web検索をオンにしました。/ai search key <キー> で Tavily のAPIキーも設定してください。"
                                    : "Web検索をオンにしました。"), true);
                            return 1;
                        }))
                        .then(Commands.literal("off").executes(ctx -> {
                            GeminiConfig.SEARCH_ENABLED.set(false);
                            GeminiConfig.SEARCH_ENABLED.save();
                            ctx.getSource().sendSuccess(() -> Component.literal("Web検索をオフにしました。"), true);
                            return 1;
                        }))
                        .then(Commands.literal("key")
                                .then(Commands.literal("clear").executes(ctx -> {
                                    GeminiConfig.TAVILY_API_KEY.set("");
                                    GeminiConfig.TAVILY_API_KEY.save();
                                    ctx.getSource().sendSuccess(() -> Component.literal("Tavily のAPIキーを削除しました。"), true);
                                    return 1;
                                }))
                                .then(Commands.argument("apiKey", StringArgumentType.word()).executes(ctx -> {
                                    String key = StringArgumentType.getString(ctx, "apiKey").trim();
                                    GeminiConfig.TAVILY_API_KEY.set(Secrets.enc(key));
                                    GeminiConfig.TAVILY_API_KEY.save();
                                    ctx.getSource().sendSuccess(() -> Component.literal("Tavily のAPIキーを設定しました（" + mask(key) + "）。")
                                            .withStyle(ChatFormatting.GREEN), false);
                                    return 1;
                                })))
                        .then(Commands.literal("results")
                                .then(Commands.argument("count", IntegerArgumentType.integer(1, 10)).executes(ctx -> {
                                    int v = IntegerArgumentType.getInteger(ctx, "count");
                                    GeminiConfig.SEARCH_MAX_RESULTS.set(v);
                                    GeminiConfig.SEARCH_MAX_RESULTS.save();
                                    ctx.getSource().sendSuccess(() -> Component.literal("1回の検索でAIに渡す結果を " + v + "件にしました。"), true);
                                    return 1;
                                })))
                        .then(Commands.literal("frequency")
                                .then(searchFrequency("low", "AIが検索するのを、最新のことを聞かれた時だけにしました。"))
                                .then(searchFrequency("normal", "AIが検索するのを、知らないことや最新のことを聞かれた時にしました。"))
                                .then(searchFrequency("high", "AIが、少しでも自信がない時は検索するようにしました。")))
                        .then(Commands.literal("limit")
                                .then(Commands.argument("count", IntegerArgumentType.integer(0, 10)).executes(ctx -> {
                                    int v = IntegerArgumentType.getInteger(ctx, "count");
                                    GeminiConfig.SEARCH_MAX_PER_MESSAGE.set(v);
                                    GeminiConfig.SEARCH_MAX_PER_MESSAGE.save();
                                    ctx.getSource().sendSuccess(() -> Component.literal("1回の話しかけで検索できる回数を " + v + "回にしました。"), true);
                                    return 1;
                                }))))
                // 会話の要約（圧縮）。/ai compact だけは誰でも（自分の会話）
                .then(Commands.literal("compact")
                        .executes(ctx -> {
                            GeminiChat.compactNow(ctx.getSource().getPlayerOrException());
                            return 1;
                        })
                        .then(Commands.literal("status")
                                .requires(s -> s.hasPermission(2))
                                .executes(ctx -> {
                                    String m = Compact.model();
                                    ctx.getSource().sendSuccess(() -> Component.literal("会話の要約: " + (GeminiConfig.COMPACT_ENABLED.get() ? "on" : "off") + " / 要約する量: " + Compact.threshold() + "トークン" + (GeminiChat.useClaude() ? "（Claude の純正の機能。Claude では最低" + Compact.CLAUDE_MIN + "）" : "") + " / 要約するモデル: " + (m.isEmpty() ? "メインと同じ" : m) + "\n要約のシステムプロンプト: " + Compact.system() + "\n要約の指示: " + Compact.prompt()), false);
                                    return 1;
                                }))
                        .then(Commands.literal("on")
                                .requires(s -> s.hasPermission(2))
                                .executes(ctx -> {
                                    GeminiConfig.COMPACT_ENABLED.set(true);
                                    GeminiConfig.COMPACT_ENABLED.save();
                                    ctx.getSource().sendSuccess(() -> Component.literal("会話が長くなったら要約するようにしました。"), true);
                                    return 1;
                                }))
                        .then(Commands.literal("off")
                                .requires(s -> s.hasPermission(2))
                                .executes(ctx -> {
                                    GeminiConfig.COMPACT_ENABLED.set(false);
                                    GeminiConfig.COMPACT_ENABLED.save();
                                    ctx.getSource().sendSuccess(() -> Component.literal("会話を自動で要約しないようにしました（/ai compact で手動ではできます）。"), true);
                                    return 1;
                                }))
                        .then(Commands.literal("threshold")
                                .requires(s -> s.hasPermission(2))
                                .then(Commands.argument("tokens", IntegerArgumentType.integer(10000, 2000000)).executes(ctx -> {
                                    int v = IntegerArgumentType.getInteger(ctx, "tokens");
                                    GeminiConfig.COMPACT_THRESHOLD.set(v);
                                    GeminiConfig.COMPACT_THRESHOLD.save();
                                    ctx.getSource().sendSuccess(() -> Component.literal("入力が " + v + "トークンを超えたら要約するようにしました。" + (v < Compact.CLAUDE_MIN ? "（Claude の純正の機能では " + Compact.CLAUDE_MIN + "トークンになります）" : "")), true);
                                    return 1;
                                })))
                        .then(Commands.literal("model")
                                .requires(s -> s.hasPermission(2))
                                .then(Commands.argument("model", StringArgumentType.greedyString()).executes(ctx -> {
                                    String m = StringArgumentType.getString(ctx, "model").trim();
                                    boolean def = m.isEmpty() || m.equalsIgnoreCase("default");
                                    GeminiConfig.COMPACT_MODEL.set(def ? "" : m);
                                    GeminiConfig.COMPACT_MODEL.save();
                                    ctx.getSource().sendSuccess(() -> Component.literal(def ? "要約するモデルを、メインと同じにしました。" : "要約するモデルを " + m + " にしました（Gemini・OpenAI互換の時と、手動の /ai compact の時に使います）。"), true);
                                    return 1;
                                })))
                        .then(Commands.literal("system")
                                .requires(s -> s.hasPermission(2))
                                .then(Commands.argument("text", StringArgumentType.greedyString()).executes(ctx -> {
                                    String v = StringArgumentType.getString(ctx, "text").trim();
                                    boolean def = v.isEmpty() || v.equalsIgnoreCase("default");
                                    GeminiConfig.COMPACT_SYSTEM.set(def ? Compact.DEFAULT_SYSTEM : v);
                                    GeminiConfig.COMPACT_SYSTEM.save();
                                    ctx.getSource().sendSuccess(() -> Component.literal(def ? "要約のシステムプロンプトを最初のものに戻しました。" : "要約のシステムプロンプトを変えました: " + v), true);
                                    return 1;
                                })))
                        .then(Commands.literal("prompt")
                                .requires(s -> s.hasPermission(2))
                                .then(Commands.argument("text", StringArgumentType.greedyString()).executes(ctx -> {
                                    String v = StringArgumentType.getString(ctx, "text").trim();
                                    boolean def = v.isEmpty() || v.equalsIgnoreCase("default");
                                    GeminiConfig.COMPACT_PROMPT.set(def ? Compact.DEFAULT_PROMPT : v);
                                    GeminiConfig.COMPACT_PROMPT.save();
                                    ctx.getSource().sendSuccess(() -> Component.literal(def ? "要約の指示を最初のものに戻しました。" : "要約の指示を変えました: " + v), true);
                                    return 1;
                                }))))
                // OP: アドバイザー（相談役。Claude の時だけ）
                .then(Commands.literal("advisor")
                        .requires(s -> s.hasPermission(2))
                        .executes(ctx -> {
                            String m = ClaudeClient.advisorModel();
                            ctx.getSource().sendSuccess(() -> Component.literal("アドバイザー: " + (m.isEmpty() ? "off" : m) + " / 1回の話しかけで相談できる回数: " + GeminiConfig.ADVISOR_MAX_USES.get() + "回 / 1回の助言の上限: " + GeminiConfig.ADVISOR_MAX_TOKENS.get() + "トークン" + (GeminiChat.useClaude() ? "" : "（つなぐ先が claude の時だけ使えます）")), false);
                            return 1;
                        })
                        .then(Commands.literal("limit")
                                .then(Commands.argument("count", IntegerArgumentType.integer(1, 10)).executes(ctx -> {
                                    int v = IntegerArgumentType.getInteger(ctx, "count");
                                    GeminiConfig.ADVISOR_MAX_USES.set(v);
                                    GeminiConfig.ADVISOR_MAX_USES.save();
                                    ctx.getSource().sendSuccess(() -> Component.literal("1回の話しかけでアドバイザーに相談できる回数を " + v + "回にしました。"), true);
                                    return 1;
                                })))
                        .then(Commands.literal("tokens")
                                .then(Commands.argument("count", IntegerArgumentType.integer(1024, 32000)).executes(ctx -> {
                                    int v = IntegerArgumentType.getInteger(ctx, "count");
                                    GeminiConfig.ADVISOR_MAX_TOKENS.set(v);
                                    GeminiConfig.ADVISOR_MAX_TOKENS.save();
                                    ctx.getSource().sendSuccess(() -> Component.literal("1回の助言の上限を " + v + "トークンにしました。"), true);
                                    return 1;
                                })))
                        .then(Commands.argument("model", StringArgumentType.word())
                                .suggests((ctx, b) -> SharedSuggestionProvider.suggest(ClaudeClient.ADVISOR_SUGGESTIONS, b))
                                .executes(ctx -> {
                                    String m = StringArgumentType.getString(ctx, "model").trim();
                                    if (m.isEmpty()) {
                                        ctx.getSource().sendFailure(Component.literal("使い方: /ai advisor <モデル名|off>"));
                                        return 0;
                                    }
                                    boolean off = m.equalsIgnoreCase("off");
                                    GeminiConfig.ADVISOR_MODEL.set(off ? "off" : m);
                                    GeminiConfig.ADVISOR_MODEL.save();
                                    ctx.getSource().sendSuccess(() -> Component.literal(off ? "アドバイザーを使わないようにしました。" : "アドバイザーを " + m + " にしました。難しい頼みごとの時に、AIがこのモデルに相談します（相談した分は " + m + " の料金がかかります）。" + (GeminiChat.useClaude() ? "" : "つなぐ先が claude の時だけ使えます（/ai provider claude）。")), true);
                                    return 1;
                                })))
                // OP: サブのモデル
                .then(Commands.literal("sub")
                        .requires(s -> s.hasPermission(2))
                        .executes(ctx -> {
                            Backend b = Backend.sub(null);
                            String k = Secrets.dec(GeminiConfig.SUB_API_KEY.get()).trim();
                            ctx.getSource().sendSuccess(() -> Component.literal("サブのモデル: " + GeminiConfig.SUB_PROVIDER.get()
                                    + " / モデル: " + (GeminiConfig.SUB_MODEL.get().isBlank() ? "未設定" : GeminiConfig.SUB_MODEL.get())
                                    + " / URL: " + (GeminiConfig.SUB_URL.get().isBlank() ? "メインと同じ" : GeminiConfig.SUB_URL.get())
                                    + " / キー: " + (k.isEmpty() ? "メインと同じ" : mask(k))
                                    + (b == null ? "（今は使いません）" : "（反応と、メインが動かない時に使います）")), false);
                            return 1;
                        })
                        .then(Commands.literal("provider")
                                .then(subProvider("none"))
                                .then(subProvider("gemini"))
                                .then(subProvider("openai"))
                                .then(subProvider("claude")))
                        .then(Commands.literal("model")
                                .then(Commands.argument("name", StringArgumentType.greedyString()).executes(ctx -> {
                                    String v = StringArgumentType.getString(ctx, "name").trim();
                                    GeminiConfig.SUB_MODEL.set(v);
                                    GeminiConfig.SUB_MODEL.save();
                                    ctx.getSource().sendSuccess(() -> Component.literal("サブのモデルを " + v + " にしました。"), true);
                                    return 1;
                                })))
                        .then(Commands.literal("url")
                                .then(Commands.literal("clear").executes(ctx -> {
                                    GeminiConfig.SUB_URL.set("");
                                    GeminiConfig.SUB_URL.save();
                                    ctx.getSource().sendSuccess(() -> Component.literal("サブのURLを、メインと同じにしました。"), true);
                                    return 1;
                                }))
                                .then(Commands.argument("url", StringArgumentType.greedyString()).executes(ctx -> {
                                    String v = StringArgumentType.getString(ctx, "url").trim();
                                    GeminiConfig.SUB_URL.set(v);
                                    GeminiConfig.SUB_URL.save();
                                    ctx.getSource().sendSuccess(() -> Component.literal("サブのURLを " + v + " にしました。"), true);
                                    return 1;
                                })))
                        .then(Commands.literal("key")
                                .then(Commands.literal("clear").executes(ctx -> {
                                    GeminiConfig.SUB_API_KEY.set("");
                                    GeminiConfig.SUB_API_KEY.save();
                                    ctx.getSource().sendSuccess(() -> Component.literal("サブのキーを消しました（メインと同じキーを使います）。"), true);
                                    return 1;
                                }))
                                .then(Commands.argument("apiKey", StringArgumentType.word()).executes(ctx -> {
                                    String v = StringArgumentType.getString(ctx, "apiKey").trim();
                                    GeminiConfig.SUB_API_KEY.set(Secrets.enc(v));
                                    GeminiConfig.SUB_API_KEY.save();
                                    ctx.getSource().sendSuccess(() -> Component.literal("サブのキーを設定しました（" + mask(v) + "）。")
                                            .withStyle(ChatFormatting.GREEN), false);
                                    return 1;
                                }))))
                // OP: かんたんモード
                .then(Commands.literal("lite")
                        .requires(s -> s.hasPermission(2))
                        .executes(ctx -> {
                            ctx.getSource().sendSuccess(() -> Component.literal("かんたんモード: " + GeminiConfig.LITE_MODE.get()
                                    + "（今は" + (Lite.enabled() ? "オン" : "オフ") + "。/ai lite <auto|on|off> で変えられます）"), false);
                            return 1;
                        })
                        .then(liteMode("auto", "OpenAI互換APIのときだけ、かんたんモードを使うようにしました。"))
                        .then(liteMode("on", "いつも、かんたんモードを使うようにしました（小さいモデル向け）。"))
                        .then(liteMode("off", "かんたんモードを使わないようにしました。")))
                // OP: つなぐ先
                .then(Commands.literal("provider")
                        .requires(s -> s.hasPermission(2))
                        .executes(ctx -> {
                            ctx.getSource().sendSuccess(() -> Component.literal("つなぐ先: "
                                    + (GeminiChat.useClaude() ? "claude" : GeminiChat.useOpenAI() ? "openai（" + GeminiConfig.OPENAI_BASE_URL.get() + "）" : "gemini")
                                    + "（/ai provider <gemini|openai> で変えられます）"), false);
                            return 1;
                        })
                        .then(provider("gemini"))
                        .then(provider("openai"))
                        .then(provider("claude")))
                // OP: Claude の設定
                .then(Commands.literal("claude")
                        .requires(s -> s.hasPermission(2))
                        .then(Commands.literal("key")
                                .then(Commands.literal("clear").executes(ctx -> {
                                    GeminiConfig.CLAUDE_API_KEY.set("");
                                    GeminiConfig.CLAUDE_API_KEY.save();
                                    ctx.getSource().sendSuccess(() -> Component.literal("Claude のAPIキーを削除しました。"), true);
                                    return 1;
                                }))
                                .then(Commands.argument("apiKey", StringArgumentType.word()).executes(ctx -> {
                                    String key = StringArgumentType.getString(ctx, "apiKey").trim();
                                    GeminiConfig.CLAUDE_API_KEY.set(Secrets.enc(key));
                                    GeminiConfig.CLAUDE_API_KEY.save();
                                    ctx.getSource().sendSuccess(() -> Component.literal("Claude のAPIキーを設定しました（" + mask(key) + "）。")
                                            .withStyle(ChatFormatting.GREEN), false);
                                    return 1;
                                }))))
                // OP: OpenAI互換APIの設定
                .then(Commands.literal("openai")
                        .requires(s -> s.hasPermission(2))
                        .then(Commands.literal("url")
                                .then(Commands.argument("url", StringArgumentType.greedyString())
                                        .executes(ctx -> {
                                            String url = StringArgumentType.getString(ctx, "url").trim();
                                            GeminiConfig.OPENAI_BASE_URL.set(url);
                                            GeminiConfig.OPENAI_BASE_URL.save();
                                            ctx.getSource().sendSuccess(() -> Component.literal(
                                                    "OpenAI互換APIのURLを " + url + " にしました。"), false);
                                            return 1;
                                        })))
                        .then(Commands.literal("key")
                                .then(Commands.literal("clear")
                                        .executes(ctx -> {
                                            GeminiConfig.OPENAI_API_KEY.set("");
                                            GeminiConfig.OPENAI_API_KEY.save();
                                            ctx.getSource().sendSuccess(() -> Component.literal("OpenAI互換APIのキーを削除しました。"), false);
                                            return 1;
                                        }))
                                .then(Commands.argument("apiKey", StringArgumentType.word())
                                        .executes(ctx -> {
                                            String key = StringArgumentType.getString(ctx, "apiKey").trim();
                                            GeminiConfig.OPENAI_API_KEY.set(Secrets.enc(key));
                                            GeminiConfig.OPENAI_API_KEY.save();
                                            ctx.getSource().sendSuccess(() -> Component.literal(
                                                    "OpenAI互換APIのキーを設定しました（" + mask(key) + "）。").withStyle(ChatFormatting.GREEN), false);
                                            return 1;
                                        }))))
        );
    }

    private static int status(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack src = ctx.getSource();
        boolean op = src.hasPermission(2);
        String kind = KeyStore.currentKind();
        StringBuilder sb = new StringBuilder("つなぐ先: ");
        if (kind.equals("claude")) sb.append("Claude（プロンプトキャッシングあり）");
        else if (kind.equals("openai")) sb.append("OpenAI互換API（" + (op ? GeminiConfig.OPENAI_BASE_URL.get() : "設定済み") + "）");
        else sb.append("Gemini");
        String server = KeyStore.serverKey(kind);
        sb.append(" / サーバーのキー: ").append(server.isEmpty() ? "未設定" : (op ? mask(server) : "設定済み"));
        if (src.getEntity() instanceof ServerPlayer p) {
            KeyStore.Resolved r = KeyStore.resolve(p, kind);
            sb.append(" / 使われるキー: ").append(r.key().isEmpty() ? "なし" : r.source());
        }
        sb.append(" / モデル: ").append(GeminiChat.currentModel());
        src.sendSuccess(() -> Component.literal(sb.toString()), false);
        return 1;
    }

    private static int commandsStatus(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack src = ctx.getSource();
        String mode = switch (CommandRunner.mode()) {
            case ALL -> "all（/tell @ai・チャットの @ai・/ai do で実行できます）";
            case DO -> "do（/ai do のときだけ実行できます）";
            case OFF -> "off（実行しません）";
        };
        StringBuilder sb = new StringBuilder("AIのコマンドの実行: ").append(mode)
                .append(" / 権限レベルの上限: ").append(GeminiConfig.COMMAND_MAX_LEVEL.get());
        if (src.getEntity() instanceof ServerPlayer p) {
            sb.append("（あなたが頼むと ").append(CommandRunner.levelFor(p)).append(" で実行）");
        }
        sb.append(" / 1回で実行できる数: ").append(GeminiConfig.MAX_COMMANDS.get())
                .append(" / 禁止: ").append(String.join(", ", CommandRunner.blocked()));
        src.sendSuccess(() -> Component.literal(sb.toString()), false);
        return 1;
    }

    private static LiteralArgumentBuilder<CommandSourceStack> commandMode(String mode) {
        return Commands.literal(mode).executes(ctx -> {
            GeminiConfig.COMMAND_MODE.set(mode);
            GeminiConfig.COMMAND_MODE.save();
            String detail = switch (mode) {
                case "all" -> "/tell @ai・チャットの @ai・/ai do で、AIがコマンドを実行できます。";
                case "do" -> "/ai do のときだけ、AIがコマンドを実行できます。";
                default -> "AIはコマンドを実行しません。";
            };
            ctx.getSource().sendSuccess(() -> Component.literal("コマンドの実行を " + mode + " にしました。" + detail), true);
            return 1;
        });
    }

    private static LiteralArgumentBuilder<CommandSourceStack> cooldown(String name, ModConfigSpec.IntValue value, String label) {
        return Commands.literal(name)
                .requires(s -> s.hasPermission(2))
                .then(Commands.argument("seconds", IntegerArgumentType.integer(0, 3600))
                        .executes(ctx -> {
                            int sec = IntegerArgumentType.getInteger(ctx, "seconds");
                            value.set(sec);
                            value.save();
                            ctx.getSource().sendSuccess(() -> Component.literal(label + " のクールダウンを " + sec + "秒にしました。"), true);
                            return 1;
                        }));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> subProvider(String type) {
        return Commands.literal(type).executes(ctx -> {
            GeminiConfig.SUB_PROVIDER.set(type);
            GeminiConfig.SUB_PROVIDER.save();
            ctx.getSource().sendSuccess(() -> Component.literal(type.equals("none") ? "サブのモデルを使わないようにしました。"
                    : "サブのモデルのつなぐ先を " + type + " にしました。" + (GeminiConfig.SUB_MODEL.get().isBlank()
                    ? "/ai sub model <名前> でモデルも決めてください。" : "")), true);
            return 1;
        });
    }

    private static LiteralArgumentBuilder<CommandSourceStack> searchFrequency(String v, String message) {
        return Commands.literal(v).executes(ctx -> {
            GeminiConfig.SEARCH_FREQUENCY.set(v);
            GeminiConfig.SEARCH_FREQUENCY.save();
            ctx.getSource().sendSuccess(() -> Component.literal(message), true);
            return 1;
        });
    }

    private static LiteralArgumentBuilder<CommandSourceStack> liteMode(String mode, String message) {
        return Commands.literal(mode).executes(ctx -> {
            GeminiConfig.LITE_MODE.set(mode);
            GeminiConfig.LITE_MODE.save();
            ctx.getSource().sendSuccess(() -> Component.literal(message), true);
            return 1;
        });
    }

    private static LiteralArgumentBuilder<CommandSourceStack> provider(String type) {
        return Commands.literal(type).executes(ctx -> {
            GeminiConfig.PROVIDER.set(type);
            GeminiConfig.PROVIDER.save();
            String detail = type.equals("claude")
                    ? "Claude（モデル: " + GeminiConfig.CLAUDE_MODEL.get() + "。プロンプトキャッシングを使います"
                    + (Secrets.dec(GeminiConfig.CLAUDE_API_KEY.get()).isBlank() ? "。/ai claude key <キー> でキーを設定してください" : "") + "）"
                    : type.equals("openai")
                    ? "OpenAI互換API（" + GeminiConfig.OPENAI_BASE_URL.get() + "、モデル: "
                    + (GeminiConfig.OPENAI_MODEL.get().isBlank() ? "未設定。/ai model <名前> で設定してください" : GeminiConfig.OPENAI_MODEL.get()) + "）"
                    : "Gemini（モデル: " + GeminiConfig.MODEL.get() + "）";
            ctx.getSource().sendSuccess(() -> Component.literal("つなぐ先を " + detail + " にしました。"), true);
            return 1;
        });
    }

    private static LiteralArgumentBuilder<CommandSourceStack> thinkingLevel(String level) {
        return Commands.literal(level).executes(ctx -> {
            GeminiConfig.THINKING_LEVEL.set(level);
            GeminiConfig.THINKING_LEVEL.save();
            String note = switch (level) {
                case "default" -> "（モデルにおまかせ）";
                case "minimal", "low" -> "（速く返事が来ます）";
                default -> "（じっくり考えますが、返事まで時間がかかります）";
            };
            ctx.getSource().sendSuccess(() -> Component.literal("考える量を " + level + " にしました" + note), false);
            return 1;
        });
    }

    private static int setKey(CommandContext<CommandSourceStack> ctx, String kind, Boolean isPublic) throws CommandSyntaxException {
        ServerPlayer p = ctx.getSource().getPlayerOrException();
        String key = StringArgumentType.getString(ctx, "apiKey").trim();
        KeyStore.setOwnKey(p, kind, key, isPublic);
        KeyStore.Entry e = KeyStore.entry(p);
        boolean shared = e != null && e.isPublic;
        String note = shared
                ? "（みんなに貸しています：/ai key use " + p.getGameProfile().getName() + " で借りられます。やめる時は /ai key share false）"
                : "（自分だけで使います。貸す時は /ai key share true）";
        ctx.getSource().sendSuccess(() -> Component.literal("あなたの" + KeyStore.kindName(kind) + "のキーを設定しました（" + mask(key) + "）" + note), false);
        return 1;
    }

    /** /ai key：自分が使うキーの一覧 */
    private static int keyStatus(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        CommandSourceStack src = ctx.getSource();
        ServerPlayer p = src.getPlayerOrException();
        boolean op = src.hasPermission(2);
        KeyStore.Entry e = KeyStore.entry(p);
        StringBuilder sb = new StringBuilder("APIキー（今のつなぐ先: " + KeyStore.kindName(KeyStore.currentKind()) + "）");
        for (String k : KeyStore.KINDS) {
            String own = KeyStore.ownKey(p, k);
            String server = KeyStore.serverKey(k);
            KeyStore.Resolved r = KeyStore.resolve(p, k);
            sb.append("\n").append(KeyStore.kindName(k)).append(": 自分 ").append(own.isEmpty() ? "なし" : mask(own))
                    .append(" / サーバー ").append(server.isEmpty() ? "なし" : (op ? mask(server) : "あり"))
                    .append(" → 使うのは ").append(r.key().isEmpty() ? "なし" : r.source());
        }
        String borrow = KeyStore.borrowing(p);
        sb.append("\n人に貸す: ").append(e != null && e.isPublic ? "はい（/ai key share false でやめる）" : "いいえ（/ai key share true で貸す）");
        if (!borrow.isEmpty()) sb.append(" / 借りている: ").append(borrow).append("さん");
        sb.append("\n設定: /ai key set <gemini|claude|openai|search> <キー>" + (op ? "、サーバーのキー: /ai key server <種類> <キー|clear>" : ""));
        src.sendSuccess(() -> Component.literal(sb.toString()), false);
        return 1;
    }

    /** /ai key server <種類> <キー|clear>（OP） */
    private static int setServerKey(CommandContext<CommandSourceStack> ctx, String kind) {
        String key = StringArgumentType.getString(ctx, "apiKey").trim();
        boolean clear = key.equalsIgnoreCase("clear");
        KeyStore.setServerKey(kind, clear ? "" : key);
        ctx.getSource().sendSuccess(() -> Component.literal(clear ? "サーバーの" + KeyStore.kindName(kind) + "のキーを削除しました。" : "サーバーの" + KeyStore.kindName(kind) + "のキーを設定しました（" + mask(key) + "）。自分のキーが無い人は、このキーを使います。"), false);
        return 1;
    }

    private static String mask(String key) {
        if (key.length() <= 8) return "****";
        return key.substring(0, 4) + "…" + key.substring(key.length() - 4);
    }
}
