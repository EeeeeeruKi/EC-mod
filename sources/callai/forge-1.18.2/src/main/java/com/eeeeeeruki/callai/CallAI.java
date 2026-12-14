package com.eeeeeeruki.callai;

import com.eeeeeeruki.callai.network.CallAINetwork;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.logging.LogUtils;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.CommandEvent;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.common.ForgeConfigSpec;
import org.slf4j.Logger;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Mod(CallAI.MOD_ID)
public class CallAI {
    public static final String MOD_ID = "callai";
    public static final Logger LOGGER = LogUtils.getLogger();

    /** /tell @ai ～ / /msg @ai ～ / /w @ai ～ を拾う */
    private static final Pattern TELL_AI = Pattern.compile(
            "^(?:minecraft:)?(?:tell|msg|w)\\s+@ai(?:\\s+(.*))?$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    public CallAI() {
        ModLoadingContext.get().registerConfig(ModConfig.Type.SERVER, GeminiConfig.SPEC);
        // サーバーだけに入っていても、クライアントの一覧で「合わない」と出ないようにする
        ModLoadingContext.get().registerExtensionPoint(net.minecraftforge.fml.IExtensionPoint.DisplayTest.class,
                () -> new net.minecraftforge.fml.IExtensionPoint.DisplayTest(() -> net.minecraftforge.network.NetworkConstants.IGNORESERVERONLY, (a, b) -> true));
        CallAINetwork.register();
        if (net.minecraftforge.fml.loading.FMLEnvironment.dist == net.minecraftforge.api.distmarker.Dist.CLIENT) {
            com.eeeeeeruki.callai.client.ClientGui.init(net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext.get().getModEventBus());
        }

        MinecraftForge.EVENT_BUS.addListener(this::onCommand);
        MinecraftForge.EVENT_BUS.addListener(this::onRegisterCommands);
        MinecraftForge.EVENT_BUS.addListener(this::onLogout);
        MinecraftForge.EVENT_BUS.addListener(this::onLogin);
        MinecraftForge.EVENT_BUS.addListener(this::onServerStopping);
        // チャットに貼られた画像のリンクを覚える（@ai の処理より先に）
        MinecraftForge.EVENT_BUS.addListener(net.minecraftforge.eventbus.api.EventPriority.HIGH, (net.minecraftforge.event.ServerChatEvent e) -> ChatImageLog.onChat(e.getPlayer(), e.getMessage()));
        // minEcraft twEEk のチャットの画像と連携
        MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.event.server.ServerStartedEvent e) -> {
            ChatImageLog.hookTweak();
            // 設定ファイルに残っているAPIキーを暗号化する
            GeminiConfig.encryptKeys();
            GeminiConfig.upgradeDefaults();
            KeyStore.migrate(e.getServer());
        });
        MinecraftForge.EVENT_BUS.addListener(this::onAdvancement);
        MinecraftForge.EVENT_BUS.addListener(net.minecraftforge.eventbus.api.EventPriority.LOWEST, this::onDeath);
    }

    private void onCommand(CommandEvent event) {
        String input = event.getParseResults().getReader().getString().trim();
        if (input.startsWith("/")) input = input.substring(1);
        Matcher m = TELL_AI.matcher(input);
        if (!m.matches()) return;

        // バニラの/tellには渡さない
        event.setCanceled(true);

        CommandSourceStack src = event.getParseResults().getContext().getSource();
        if (!(src.getEntity() instanceof ServerPlayer player)) {
            // コンソール・コマンドブロック・ファンクションから
            String msg = m.group(1) == null ? "" : m.group(1).trim();
            if (!msg.isEmpty()) GeminiChat.askConsole(src, msg);
            return;
        }

        String message = m.group(1) == null ? "" : m.group(1).trim();
        if (message.isEmpty()) {
            com.eeeeeeruki.callai.Compat.send(player, new net.minecraft.network.chat.TextComponent("使い方: /tell @ai <メッセージ>").withStyle(ChatFormatting.YELLOW));
            return;
        }
        GeminiChat.talk(player, message);
    }

    private void onRegisterCommands(RegisterCommandsEvent event) {
        CommandDispatcher<CommandSourceStack> d = event.getDispatcher();
        d.register(Commands.literal("ai")
                // 誰でも: 自分の会話をリセット
                .then(Commands.literal("reset")
                        .executes(ctx -> {
                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                            GeminiChat.reset(p.getUUID());
                            ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent("AIとの会話をリセットしました。"), false);
                            return 1;
                        }))
                // 誰でも: 状態を見る
                .then(Commands.literal("status")
                        .executes(CallAI::status))
                // 誰でも: 画面の読み取り
                .then(Commands.literal("read")
                        .executes(ctx -> {
                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                            boolean on = ReadSettings.isEnabled(p);
                            ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent(
                                    "画面の読み取り: " + (on ? "オン" : "オフ") + "（/ai read true か false で切り替えます）"), false);
                            return 1;
                        })
                        .then(Commands.argument("enabled", BoolArgumentType.bool())
                                .executes(ctx -> {
                                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                                    boolean on = BoolArgumentType.getBool(ctx, "enabled");
                                    ReadSettings.set(p, on);
                                    String msg = on
                                            ? "画面の読み取りをオンにしました。AIに話しかけると、そのときのあなたの画面もAIに送られます。"
                                            : "画面の読み取りをオフにしました。";
                                    ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent(msg)
                                            .withStyle(on ? ChatFormatting.GREEN : ChatFormatting.WHITE), false);
                                    if (on && !CallAINetwork.clientHasMod(p)) {
                                        com.eeeeeeruki.callai.Compat.send(p, new net.minecraft.network.chat.TextComponent("※画面を読み取るには、あなたのMinecraftにもCall AIを入れる必要があります。")
                                                .withStyle(ChatFormatting.YELLOW));
                                    }
                                    return 1;
                                })))
                // 誰でも: Geminiにコマンドでやってもらう
                .then(Commands.literal("do")
                        .then(Commands.argument("instruction", StringArgumentType.greedyString())
                                .executes(ctx -> {
                                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                                    String text = StringArgumentType.getString(ctx, "instruction").trim();
                                    if (text.isEmpty()) {
                                        ctx.getSource().sendFailure(new net.minecraft.network.chat.TextComponent("使い方: /ai do <やってほしいこと>"));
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
                                            ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent(
                                                    "AIがコマンドを実行するときの権限レベルの上限を " + level
                                                            + " にしました。話しかけた人の権限がこれより低い時は、その人の権限で実行します。"), true);
                                            return 1;
                                        })))
                        .then(Commands.literal("block")
                                .requires(s -> s.hasPermission(2))
                                .then(Commands.argument("name", StringArgumentType.word())
                                        .suggests((ctx, b) -> SharedSuggestionProvider.suggest(
                                                ctx.getSource().getServer().getCommands().getDispatcher().getRoot().getChildren()
                                                        .stream().map(n -> n.getName()).toList(), b))
                                        .executes(ctx -> {
                                            String name = StringArgumentType.getString(ctx, "name");
                                            boolean added = CommandRunner.block(name);
                                            ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent(added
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
                                                ctx.getSource().sendFailure(new net.minecraft.network.chat.TextComponent("/" + name + " は禁止リストに入っていません。"));
                                                return 0;
                                            }
                                            ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent(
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
                                            ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent(
                                                    "デフォルトのキーを設定しました（" + mask(key) + "）。自分でキーを設定していない人は、このキーでAIと話します。")
                                                    .withStyle(ChatFormatting.GREEN), false);
                                            return 1;
                                        })))
                        .then(Commands.literal("clear")
                                .executes(ctx -> {
                                    KeyStore.setDefaultKey("");
                                    ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent("デフォルトのキーを削除しました。"), false);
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
                                    ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent("あなたのキーを全部削除しました。"), false);
                                    return 1;
                                })
                                .then(Commands.literal("gemini").executes(ctx -> {
                                    KeyStore.clearOwnKey(ctx.getSource().getPlayerOrException(), "gemini");
                                    ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent("あなたの" + KeyStore.kindName("gemini") + "のキーを削除しました。"), false);
                                    return 1;
                                }))
                                .then(Commands.literal("claude").executes(ctx -> {
                                    KeyStore.clearOwnKey(ctx.getSource().getPlayerOrException(), "claude");
                                    ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent("あなたの" + KeyStore.kindName("claude") + "のキーを削除しました。"), false);
                                    return 1;
                                }))
                                .then(Commands.literal("openai").executes(ctx -> {
                                    KeyStore.clearOwnKey(ctx.getSource().getPlayerOrException(), "openai");
                                    ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent("あなたの" + KeyStore.kindName("openai") + "のキーを削除しました。"), false);
                                    return 1;
                                }))
                                .then(Commands.literal("search").executes(ctx -> {
                                    KeyStore.clearOwnKey(ctx.getSource().getPlayerOrException(), "search");
                                    ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent("あなたの" + KeyStore.kindName("search") + "のキーを削除しました。"), false);
                                    return 1;
                                })))
                        .then(Commands.literal("share")
                                .then(Commands.literal("true").executes(ctx -> {
                                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                                    KeyStore.setPublic(p, true);
                                    ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent("あなたのキーを、みんなに貸すようにしました（/ai key use " + p.getGameProfile().getName() + " で借りられます）。"), false);
                                    return 1;
                                }))
                                .then(Commands.literal("false").executes(ctx -> {
                                    KeyStore.setPublic(ctx.getSource().getPlayerOrException(), false);
                                    ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent("あなたのキーを、自分だけで使うようにしました。"), false);
                                    return 1;
                                })))
                        .then(Commands.literal("list")
                                .executes(ctx -> {
                                    List<String> names = KeyStore.lenderInfo(ctx.getSource().getServer());
                                    String msg = names.isEmpty()
                                            ? "借りられるキーはまだありません。"
                                            : "借りられるキー（/ai key use <名前>）: " + String.join("、", names);
                                    ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent(msg), false);
                                    return 1;
                                }))
                        .then(Commands.literal("use")
                                .executes(ctx -> {
                                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                                    KeyStore.stopUsing(p);
                                    ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent("キーを借りるのをやめました。自分のキー（無ければサーバーのキー）を使います。"), false);
                                    return 1;
                                })
                                .then(Commands.argument("name", StringArgumentType.word())
                                        .suggests((ctx, b) -> SharedSuggestionProvider.suggest(KeyStore.lenders(ctx.getSource().getServer()), b))
                                        .executes(ctx -> {
                                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                                            String name = StringArgumentType.getString(ctx, "name");
                                            String lender = KeyStore.use(p, name);
                                            if (lender == null) {
                                                ctx.getSource().sendFailure(new net.minecraft.network.chat.TextComponent(name + " さんの借りられるキーが見つかりません。/ai key list で確認できます。"));
                                                return 0;
                                            }
                                            ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent(lender + "さんのキーを借りました。" + lender + "さんが持っている種類のキーは、" + lender + "さんのキーで話します。やめる時は /ai key use です。"), false);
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
                            ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent(
                                    "返事を待つ最大秒数: " + GeminiConfig.TIMEOUT_SECONDS.get() + "秒（/ai timeout <5〜600> で変えられます）"), false);
                            return 1;
                        })
                        .then(Commands.argument("seconds", IntegerArgumentType.integer(5, 600))
                                .executes(ctx -> {
                                    int sec = IntegerArgumentType.getInteger(ctx, "seconds");
                                    GeminiConfig.TIMEOUT_SECONDS.set(sec);
                                    GeminiConfig.TIMEOUT_SECONDS.save();
                                    ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent("返事を待つ最大秒数を " + sec + "秒にしました。"), false);
                                    return 1;
                                })))
                // OP: 考える量
                .then(Commands.literal("thinking")
                        .requires(s -> s.hasPermission(2))
                        .executes(ctx -> {
                            ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent(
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
                                    ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent((claude ? "Claudeの" : openai ? "OpenAI互換APIの" : "Geminiの")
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
                            ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent(m <= 0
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
                                    ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent(m <= 0
                                            ? "チャットに貼られた画像をAIに見せないようにしました。"
                                            : "チャットに貼られた画像を、" + m + "分前のものまでAIに見せるようにしました。"), false);
                                    return 1;
                                })))
                // クールダウン（見るのは誰でも、変えるのはOP）
                .then(Commands.literal("cooldown")
                        .executes(ctx -> {
                            ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent("AIのクールダウン（プレイヤーごと）/ tell: "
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
                            ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent("AIの名前: " + GeminiConfig.BOT_NAME.get()
                                    + "（/ai name <名前> で変えられます）"), false);
                            return 1;
                        })
                        .then(Commands.argument("name", StringArgumentType.greedyString())
                                .executes(ctx -> {
                                    String name = StringArgumentType.getString(ctx, "name").trim();
                                    if (name.isEmpty() || name.length() > 32) {
                                        ctx.getSource().sendFailure(new net.minecraft.network.chat.TextComponent("名前は1〜32文字にしてください。"));
                                        return 0;
                                    }
                                    GeminiConfig.BOT_NAME.set(name);
                                    GeminiConfig.BOT_NAME.save();
                                    ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent("AIの名前を「" + name
                                            + "」にしました。ささやきやチャットにこの名前で出ます。").withStyle(ChatFormatting.GREEN), true);
                                    return 1;
                                })))
                // OP: Web検索（Tavily）
                .then(Commands.literal("search")
                        .requires(s -> s.hasPermission(2))
                        .executes(ctx -> {
                            String k = Secrets.dec(GeminiConfig.TAVILY_API_KEY.get()).trim();
                            ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent("Web検索（Tavily）: "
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
                            ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent(Secrets.dec(GeminiConfig.TAVILY_API_KEY.get()).isBlank()
                                    ? "Web検索をオンにしました。/ai search key <キー> で Tavily のAPIキーも設定してください。"
                                    : "Web検索をオンにしました。"), true);
                            return 1;
                        }))
                        .then(Commands.literal("off").executes(ctx -> {
                            GeminiConfig.SEARCH_ENABLED.set(false);
                            GeminiConfig.SEARCH_ENABLED.save();
                            ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent("Web検索をオフにしました。"), true);
                            return 1;
                        }))
                        .then(Commands.literal("key")
                                .then(Commands.literal("clear").executes(ctx -> {
                                    GeminiConfig.TAVILY_API_KEY.set("");
                                    GeminiConfig.TAVILY_API_KEY.save();
                                    ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent("Tavily のAPIキーを削除しました。"), true);
                                    return 1;
                                }))
                                .then(Commands.argument("apiKey", StringArgumentType.word()).executes(ctx -> {
                                    String key = StringArgumentType.getString(ctx, "apiKey").trim();
                                    GeminiConfig.TAVILY_API_KEY.set(Secrets.enc(key));
                                    GeminiConfig.TAVILY_API_KEY.save();
                                    ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent("Tavily のAPIキーを設定しました（" + mask(key) + "）。")
                                            .withStyle(ChatFormatting.GREEN), false);
                                    return 1;
                                })))
                        .then(Commands.literal("results")
                                .then(Commands.argument("count", IntegerArgumentType.integer(1, 10)).executes(ctx -> {
                                    int v = IntegerArgumentType.getInteger(ctx, "count");
                                    GeminiConfig.SEARCH_MAX_RESULTS.set(v);
                                    GeminiConfig.SEARCH_MAX_RESULTS.save();
                                    ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent("1回の検索でAIに渡す結果を " + v + "件にしました。"), true);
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
                                    ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent("1回の話しかけで検索できる回数を " + v + "回にしました。"), true);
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
                                    ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent("会話の要約: " + (GeminiConfig.COMPACT_ENABLED.get() ? "on" : "off") + " / 要約する量: " + Compact.threshold() + "トークン" + (GeminiChat.useClaude() ? "（Claude の純正の機能。Claude では最低" + Compact.CLAUDE_MIN + "）" : "") + " / 要約するモデル: " + (m.isEmpty() ? "メインと同じ" : m) + "\n要約のシステムプロンプト: " + Compact.system() + "\n要約の指示: " + Compact.prompt()), false);
                                    return 1;
                                }))
                        .then(Commands.literal("on")
                                .requires(s -> s.hasPermission(2))
                                .executes(ctx -> {
                                    GeminiConfig.COMPACT_ENABLED.set(true);
                                    GeminiConfig.COMPACT_ENABLED.save();
                                    ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent("会話が長くなったら要約するようにしました。"), true);
                                    return 1;
                                }))
                        .then(Commands.literal("off")
                                .requires(s -> s.hasPermission(2))
                                .executes(ctx -> {
                                    GeminiConfig.COMPACT_ENABLED.set(false);
                                    GeminiConfig.COMPACT_ENABLED.save();
                                    ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent("会話を自動で要約しないようにしました（/ai compact で手動ではできます）。"), true);
                                    return 1;
                                }))
                        .then(Commands.literal("threshold")
                                .requires(s -> s.hasPermission(2))
                                .then(Commands.argument("tokens", IntegerArgumentType.integer(10000, 2000000)).executes(ctx -> {
                                    int v = IntegerArgumentType.getInteger(ctx, "tokens");
                                    GeminiConfig.COMPACT_THRESHOLD.set(v);
                                    GeminiConfig.COMPACT_THRESHOLD.save();
                                    ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent("入力が " + v + "トークンを超えたら要約するようにしました。" + (v < Compact.CLAUDE_MIN ? "（Claude の純正の機能では " + Compact.CLAUDE_MIN + "トークンになります）" : "")), true);
                                    return 1;
                                })))
                        .then(Commands.literal("model")
                                .requires(s -> s.hasPermission(2))
                                .then(Commands.argument("model", StringArgumentType.greedyString()).executes(ctx -> {
                                    String m = StringArgumentType.getString(ctx, "model").trim();
                                    boolean def = m.isEmpty() || m.equalsIgnoreCase("default");
                                    GeminiConfig.COMPACT_MODEL.set(def ? "" : m);
                                    GeminiConfig.COMPACT_MODEL.save();
                                    ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent(def ? "要約するモデルを、メインと同じにしました。" : "要約するモデルを " + m + " にしました（Gemini・OpenAI互換の時と、手動の /ai compact の時に使います）。"), true);
                                    return 1;
                                })))
                        .then(Commands.literal("system")
                                .requires(s -> s.hasPermission(2))
                                .then(Commands.argument("text", StringArgumentType.greedyString()).executes(ctx -> {
                                    String v = StringArgumentType.getString(ctx, "text").trim();
                                    boolean def = v.isEmpty() || v.equalsIgnoreCase("default");
                                    GeminiConfig.COMPACT_SYSTEM.set(def ? Compact.DEFAULT_SYSTEM : v);
                                    GeminiConfig.COMPACT_SYSTEM.save();
                                    ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent(def ? "要約のシステムプロンプトを最初のものに戻しました。" : "要約のシステムプロンプトを変えました: " + v), true);
                                    return 1;
                                })))
                        .then(Commands.literal("prompt")
                                .requires(s -> s.hasPermission(2))
                                .then(Commands.argument("text", StringArgumentType.greedyString()).executes(ctx -> {
                                    String v = StringArgumentType.getString(ctx, "text").trim();
                                    boolean def = v.isEmpty() || v.equalsIgnoreCase("default");
                                    GeminiConfig.COMPACT_PROMPT.set(def ? Compact.DEFAULT_PROMPT : v);
                                    GeminiConfig.COMPACT_PROMPT.save();
                                    ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent(def ? "要約の指示を最初のものに戻しました。" : "要約の指示を変えました: " + v), true);
                                    return 1;
                                }))))
                // OP: アドバイザー（相談役。Claude の時だけ）
                .then(Commands.literal("advisor")
                        .requires(s -> s.hasPermission(2))
                        .executes(ctx -> {
                            String m = ClaudeClient.advisorModel();
                            ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent("アドバイザー: " + (m.isEmpty() ? "off" : m) + " / 1回の話しかけで相談できる回数: " + GeminiConfig.ADVISOR_MAX_USES.get() + "回 / 1回の助言の上限: " + GeminiConfig.ADVISOR_MAX_TOKENS.get() + "トークン" + (GeminiChat.useClaude() ? "" : "（つなぐ先が claude の時だけ使えます）")), false);
                            return 1;
                        })
                        .then(Commands.literal("limit")
                                .then(Commands.argument("count", IntegerArgumentType.integer(1, 10)).executes(ctx -> {
                                    int v = IntegerArgumentType.getInteger(ctx, "count");
                                    GeminiConfig.ADVISOR_MAX_USES.set(v);
                                    GeminiConfig.ADVISOR_MAX_USES.save();
                                    ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent("1回の話しかけでアドバイザーに相談できる回数を " + v + "回にしました。"), true);
                                    return 1;
                                })))
                        .then(Commands.literal("tokens")
                                .then(Commands.argument("count", IntegerArgumentType.integer(1024, 32000)).executes(ctx -> {
                                    int v = IntegerArgumentType.getInteger(ctx, "count");
                                    GeminiConfig.ADVISOR_MAX_TOKENS.set(v);
                                    GeminiConfig.ADVISOR_MAX_TOKENS.save();
                                    ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent("1回の助言の上限を " + v + "トークンにしました。"), true);
                                    return 1;
                                })))
                        .then(Commands.argument("model", StringArgumentType.word())
                                .suggests((ctx, b) -> SharedSuggestionProvider.suggest(ClaudeClient.ADVISOR_SUGGESTIONS, b))
                                .executes(ctx -> {
                                    String m = StringArgumentType.getString(ctx, "model").trim();
                                    if (m.isEmpty()) {
                                        ctx.getSource().sendFailure(new net.minecraft.network.chat.TextComponent("使い方: /ai advisor <モデル名|off>"));
                                        return 0;
                                    }
                                    boolean off = m.equalsIgnoreCase("off");
                                    GeminiConfig.ADVISOR_MODEL.set(off ? "off" : m);
                                    GeminiConfig.ADVISOR_MODEL.save();
                                    ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent(off ? "アドバイザーを使わないようにしました。" : "アドバイザーを " + m + " にしました。難しい頼みごとの時に、AIがこのモデルに相談します（相談した分は " + m + " の料金がかかります）。" + (GeminiChat.useClaude() ? "" : "つなぐ先が claude の時だけ使えます（/ai provider claude）。")), true);
                                    return 1;
                                })))
                // OP: サブのモデル
                .then(Commands.literal("sub")
                        .requires(s -> s.hasPermission(2))
                        .executes(ctx -> {
                            Backend b = Backend.sub(null);
                            String k = Secrets.dec(GeminiConfig.SUB_API_KEY.get()).trim();
                            ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent("サブのモデル: " + GeminiConfig.SUB_PROVIDER.get()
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
                                    ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent("サブのモデルを " + v + " にしました。"), true);
                                    return 1;
                                })))
                        .then(Commands.literal("url")
                                .then(Commands.literal("clear").executes(ctx -> {
                                    GeminiConfig.SUB_URL.set("");
                                    GeminiConfig.SUB_URL.save();
                                    ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent("サブのURLを、メインと同じにしました。"), true);
                                    return 1;
                                }))
                                .then(Commands.argument("url", StringArgumentType.greedyString()).executes(ctx -> {
                                    String v = StringArgumentType.getString(ctx, "url").trim();
                                    GeminiConfig.SUB_URL.set(v);
                                    GeminiConfig.SUB_URL.save();
                                    ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent("サブのURLを " + v + " にしました。"), true);
                                    return 1;
                                })))
                        .then(Commands.literal("key")
                                .then(Commands.literal("clear").executes(ctx -> {
                                    GeminiConfig.SUB_API_KEY.set("");
                                    GeminiConfig.SUB_API_KEY.save();
                                    ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent("サブのキーを消しました（メインと同じキーを使います）。"), true);
                                    return 1;
                                }))
                                .then(Commands.argument("apiKey", StringArgumentType.word()).executes(ctx -> {
                                    String v = StringArgumentType.getString(ctx, "apiKey").trim();
                                    GeminiConfig.SUB_API_KEY.set(Secrets.enc(v));
                                    GeminiConfig.SUB_API_KEY.save();
                                    ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent("サブのキーを設定しました（" + mask(v) + "）。")
                                            .withStyle(ChatFormatting.GREEN), false);
                                    return 1;
                                }))))
                // OP: かんたんモード
                .then(Commands.literal("lite")
                        .requires(s -> s.hasPermission(2))
                        .executes(ctx -> {
                            ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent("かんたんモード: " + GeminiConfig.LITE_MODE.get()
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
                            ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent("つなぐ先: "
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
                                    ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent("Claude のAPIキーを削除しました。"), true);
                                    return 1;
                                }))
                                .then(Commands.argument("apiKey", StringArgumentType.word()).executes(ctx -> {
                                    String key = StringArgumentType.getString(ctx, "apiKey").trim();
                                    GeminiConfig.CLAUDE_API_KEY.set(Secrets.enc(key));
                                    GeminiConfig.CLAUDE_API_KEY.save();
                                    ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent("Claude のAPIキーを設定しました（" + mask(key) + "）。")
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
                                            ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent(
                                                    "OpenAI互換APIのURLを " + url + " にしました。"), false);
                                            return 1;
                                        })))
                        .then(Commands.literal("key")
                                .then(Commands.literal("clear")
                                        .executes(ctx -> {
                                            GeminiConfig.OPENAI_API_KEY.set("");
                                            GeminiConfig.OPENAI_API_KEY.save();
                                            ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent("OpenAI互換APIのキーを削除しました。"), false);
                                            return 1;
                                        }))
                                .then(Commands.argument("apiKey", StringArgumentType.word())
                                        .executes(ctx -> {
                                            String key = StringArgumentType.getString(ctx, "apiKey").trim();
                                            GeminiConfig.OPENAI_API_KEY.set(Secrets.enc(key));
                                            GeminiConfig.OPENAI_API_KEY.save();
                                            ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent(
                                                    "OpenAI互換APIのキーを設定しました（" + mask(key) + "）。").withStyle(ChatFormatting.GREEN), false);
                                            return 1;
                                        }))))
        );
    }

    private void onAdvancement(net.minecraftforge.event.entity.player.AdvancementEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer sp)) return;
        net.minecraft.advancements.DisplayInfo d = event.getAdvancement().getDisplay();
        if (d == null) return;
        Reactions.onAdvancement(sp, d.getFrame().getName(), d.getTitle().getString(), d.getDescription().getString());
    }

    private void onDeath(net.minecraftforge.event.entity.living.LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer sp)) return;
        Reactions.onDeath(sp, sp.getCombatTracker().getDeathMessage().getString());
    }

    private void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) KeyStore.updateName(sp);
    }

    private void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        GeminiChat.forget(event.getEntity().getUUID());
    }

    private void onServerStopping(ServerStoppingEvent event) {
        ChatImageLog.clear();
        GeminiChat.clearAll();
        KeyStore.unload();
        ReadSettings.unload();
        Reactions.unload();
        Memory.unload();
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
        src.sendSuccess(new net.minecraft.network.chat.TextComponent(sb.toString()), false);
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
        src.sendSuccess(new net.minecraft.network.chat.TextComponent(sb.toString()), false);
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
            ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent("コマンドの実行を " + mode + " にしました。" + detail), true);
            return 1;
        });
    }

    private static LiteralArgumentBuilder<CommandSourceStack> cooldown(String name, ForgeConfigSpec.IntValue value, String label) {
        return Commands.literal(name)
                .requires(s -> s.hasPermission(2))
                .then(Commands.argument("seconds", IntegerArgumentType.integer(0, 3600))
                        .executes(ctx -> {
                            int sec = IntegerArgumentType.getInteger(ctx, "seconds");
                            value.set(sec);
                            value.save();
                            ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent(label + " のクールダウンを " + sec + "秒にしました。"), true);
                            return 1;
                        }));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> subProvider(String type) {
        return Commands.literal(type).executes(ctx -> {
            GeminiConfig.SUB_PROVIDER.set(type);
            GeminiConfig.SUB_PROVIDER.save();
            ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent(type.equals("none") ? "サブのモデルを使わないようにしました。"
                    : "サブのモデルのつなぐ先を " + type + " にしました。" + (GeminiConfig.SUB_MODEL.get().isBlank()
                    ? "/ai sub model <名前> でモデルも決めてください。" : "")), true);
            return 1;
        });
    }

    private static LiteralArgumentBuilder<CommandSourceStack> searchFrequency(String v, String message) {
        return Commands.literal(v).executes(ctx -> {
            GeminiConfig.SEARCH_FREQUENCY.set(v);
            GeminiConfig.SEARCH_FREQUENCY.save();
            ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent(message), true);
            return 1;
        });
    }

    private static LiteralArgumentBuilder<CommandSourceStack> liteMode(String mode, String message) {
        return Commands.literal(mode).executes(ctx -> {
            GeminiConfig.LITE_MODE.set(mode);
            GeminiConfig.LITE_MODE.save();
            ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent(message), true);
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
            ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent("つなぐ先を " + detail + " にしました。"), true);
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
            ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent("考える量を " + level + " にしました" + note), false);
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
        ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent("あなたの" + KeyStore.kindName(kind) + "のキーを設定しました（" + mask(key) + "）" + note), false);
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
        src.sendSuccess(new net.minecraft.network.chat.TextComponent(sb.toString()), false);
        return 1;
    }

    /** /ai key server <種類> <キー|clear>（OP） */
    private static int setServerKey(CommandContext<CommandSourceStack> ctx, String kind) {
        String key = StringArgumentType.getString(ctx, "apiKey").trim();
        boolean clear = key.equalsIgnoreCase("clear");
        KeyStore.setServerKey(kind, clear ? "" : key);
        ctx.getSource().sendSuccess(new net.minecraft.network.chat.TextComponent(clear ? "サーバーの" + KeyStore.kindName(kind) + "のキーを削除しました。" : "サーバーの" + KeyStore.kindName(kind) + "のキーを設定しました（" + mask(key) + "）。自分のキーが無い人は、このキーを使います。"), false);
        return 1;
    }

    private static String mask(String key) {
        if (key.length() <= 8) return "****";
        return key.substring(0, 4) + "…" + key.substring(key.length() - 4);
    }
}
