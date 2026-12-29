package com.eeeeeeruki.minecrafttweak.mention;

import com.eeeeeeruki.minecrafttweak.mention.api.AiStatusApi;
import com.eeeeeeruki.minecrafttweak.mention.network.MentionNetwork;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.ServerChatEvent;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

public final class ServerChatHandler {
    private static final int SNIPPET_SHOWN = 20;
    private static final Pattern GEMINI = Pattern.compile("(?i)(?<![A-Za-z0-9_])@(?:ai|gemini)(?![A-Za-z0-9_])");

    /** チャットの @ai で、いま考え中・返信待ちの数（何人かが同時に聞いても表示が途中で消えないように数える） */
    private static int aiThinking = 0;
    private static int aiReplying = 0;

    private ServerChatHandler() {}

    /** サーバーが止まった時に数を戻す（シングルプレイで別のワールドを開いた時のため） */
    public static void resetAi() {
        aiThinking = 0;
        aiReplying = 0;
    }

    /** 数に合わせて、全員の画面の「AIが考え中／返信中」を更新する（サーバーのスレッドで呼ぶ） */
    private static void updateAiStatus(MinecraftServer server, String bot) {
        int state = aiReplying > 0 ? AiStatusApi.REPLYING : aiThinking > 0 ? AiStatusApi.THINKING : AiStatusApi.IDLE;
        MentionNetwork.broadcastAiStatus(server, bot, state);
    }

    public static void onChat(ServerChatEvent event) {

        if (!com.eeeeeeruki.minecrafttweak.feature.client.MentionFeature.on()) return; // minEcraft twEEk: 機能がオフなら何もしない
        ServerPlayer sender = event.getPlayer();
        MinecraftServer server = sender.getServer();
        if (server == null) return;

        String raw = event.getMessage();
        ReplyTracker.Pending reply = ReplyTracker.take(sender, raw);
        MentionParser.Result result = MentionParser.parse(raw, sender, server);

        if (result.everyoneDenied()) {
            com.eeeeeeruki.minecrafttweak.compat.Texts.sendSystem(sender, com.eeeeeeruki.minecrafttweak.compat.Texts.translatableWithFallback(
                    "minecrafttweak.mention.everyone_denied", "@everyone はOPのみ使用できます。")
                    .withStyle(ChatFormatting.RED));
        }
        if (!result.changed() && reply == null) return;

        MutableComponent body = result.changed() ? result.message() : new net.minecraft.network.chat.TextComponent(raw);
        Map<ServerPlayer, Integer> targets = result.targets();

        if (reply != null) {
            body = replyHeader(reply.target(), reply.snippet()).append(body);
            ServerPlayer replied = server.getPlayerList().getPlayerByName(reply.target());
            if (replied != null && replied != sender) {
                // 名前でメンションもされている時は、そっちの通知を優先する
                targets.merge(replied, MentionParser.KIND_REPLY,
                        (old, now) -> old == MentionParser.KIND_PLAYER ? old : now);
            }
        }

        // 1.19 より前は「<名前> 文」の形で渡す決まり（文だけを渡すと名前が消える）
        event.setComponent(new net.minecraft.network.chat.TranslatableComponent("chat.type.text", sender.getDisplayName(), body));

        String senderName = sender.getGameProfile().getName();
        for (Map.Entry<ServerPlayer, Integer> e : targets.entrySet()) {
            MentionNetwork.sendMention(e.getKey(), senderName, raw, e.getValue());
        }

        if (result.ai()) askAi(server, sender, raw);
    }

    /** チャットで @ai（@gemini）された時：AI に聞いて、返事をチャットに出す */
    private static void askAi(MinecraftServer server, ServerPlayer sender, String raw) {
        String bot = CallAiBridge.botName();
        String question = GEMINI.matcher(raw).replaceAll("").trim();
        if (question.isEmpty()) question = raw;
        UUID uuid = sender.getUUID();
        String askerName = sender.getGameProfile().getName();

        // 先に数えておく（返事がすぐ返ってきても数がずれないように）
        aiThinking++;
        boolean started = CallAiBridge.ask(sender, question, (text, error) -> {
            aiThinking = Math.max(0, aiThinking - 1);
            if (error != null) {
                updateAiStatus(server, bot);
                ServerPlayer p = server.getPlayerList().getPlayer(uuid);
                if (p != null) {
                    com.eeeeeeruki.minecrafttweak.compat.Texts.sendSystem(p, new net.minecraft.network.chat.TextComponent(bot + "から返事をもらえませんでした: " + error)
                            .withStyle(ChatFormatting.RED));
                }
                return;
            }
            // 「AIが返信中」を少し見せてから、チャットに返事を出す
            aiReplying++;
            updateAiStatus(server, bot);
            CompletableFuture.delayedExecutor(CallAiBridge.replyDelayMs(text), TimeUnit.MILLISECONDS)
                    .execute(() -> server.execute(() -> {
                        aiReplying = Math.max(0, aiReplying - 1);
                        updateAiStatus(server, bot);
                        MutableComponent line = new net.minecraft.network.chat.TextComponent("<").append(
                                        new net.minecraft.network.chat.TextComponent(bot).withStyle(ChatFormatting.LIGHT_PURPLE))
                                .append(new net.minecraft.network.chat.TextComponent("> "))
                                .append(replyHeader(askerName, raw))
                                .append(new net.minecraft.network.chat.TextComponent(text));
                        server.getPlayerList().broadcastMessage(line, net.minecraft.network.chat.ChatType.SYSTEM, net.minecraft.Util.NIL_UUID);
                        ServerPlayer p = server.getPlayerList().getPlayer(uuid);
                        if (p != null) MentionNetwork.sendMention(p, bot, text, MentionParser.KIND_REPLY);
                    }));
        });
        if (!started) aiThinking = Math.max(0, aiThinking - 1);
        updateAiStatus(server, bot);
    }

    /** 「↪名前「元のメッセージ」 」の部分。カーソルを合わせると元のメッセージが全部見える */
    static MutableComponent replyHeader(String target, String snippet) {
        String shown = snippet.length() > SNIPPET_SHOWN ? snippet.substring(0, SNIPPET_SHOWN) + "…" : snippet;
        HoverEvent hover = new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                new net.minecraft.network.chat.TextComponent(target + ": " + snippet));
        return new net.minecraft.network.chat.TextComponent("↪").withStyle(s -> s.withColor(ChatFormatting.GRAY).withHoverEvent(hover))
                .append(new net.minecraft.network.chat.TextComponent(target).withStyle(ChatFormatting.AQUA))
                .append(new net.minecraft.network.chat.TextComponent("「" + shown + "」 ").withStyle(ChatFormatting.GRAY));
    }
}
