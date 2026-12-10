//#file-if CHATX
package com.eeeeeeruki.minecrafttweak.chat;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;
import com.eeeeeeruki.minecrafttweak.feature.client.ChatExtrasFeature;
import com.eeeeeeruki.minecrafttweak.server.DiceThrow;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.network.chat.ChatType;
import net.minecraft.network.chat.PlayerChatMessage;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * チャットの追加機能（サーバー）: メッセージの削除。
 * 全員に流したプレイヤーのチャットを「送った人・salt・時刻」で覚えておき、消してよいかを確かめてから全員に知らせる。
 * - 自分のメッセージは誰でも消せる。ほかの人のメッセージとシステムメッセージは OP レベル 1 から。
 * - その人のメッセージをすべて消すのは OP レベル 4 だけ。
 * ログ（サーバーのログ・latest.log）は書きかえない。
 */
public final class ChatExtrasServer {
    private ChatExtrasServer() {
    }

    private record Sent(UUID sender, String name) {
    }

    /** 覚えておくメッセージの数（メモリの方針で、古いものから忘れる） */
    private static final int KEEP = 1000;
    private static final Map<String, Sent> SENT = Collections.synchronizedMap(new LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Sent> eldest) {
            return size() > KEEP;
        }
    });

    private static boolean enabled() {
        return ChatExtrasFeature.INSTANCE != null && ChatExtrasFeature.INSTANCE.isEnabledLocally();
    }

    public static void remember(PlayerChatMessage message, ServerPlayer sender, ChatType.Bound bound) {
        if (!enabled() || message == null) {
            return;
        }
        String name = sender != null ? sender.getGameProfile().getName() : bound.name().getString();
        SENT.put(ChatExtras.key(message.sender(), message.salt(), message.timeStamp().toEpochMilli()),
                new Sent(message.sender(), name));
    }

    /** プレイヤーから「消して」が届いた（サーバーのメインスレッド）。 */
    public static void onUpload(ServerPlayer player, byte[] data) {
        MinecraftServer server = player.getServer();
        if (server == null || !enabled()) {
            return;
        }
        JsonObject in;
        try {
            in = JsonParser.parseString(new String(data, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (RuntimeException e) {
            return;
        }
        String op = in.has("op") ? in.get("op").getAsString() : "";
        JsonObject out = new JsonObject();
        out.addProperty("op", op);
        switch (op) {
            case "del" -> {
                String key = in.get("k").getAsString();
                Sent sent = SENT.get(key);
                if (sent == null) {
                    return; // 覚えていない（古すぎる）メッセージ
                }
                if (!player.getUUID().equals(sent.sender()) && !player.hasPermissions(1)) {
                    return;
                }
                out.addProperty("k", key);
                out.addProperty("n", sent.name());
                MinecraftTweak.LOGGER.info("[twEEk] {} deleted a chat message from {}", player.getGameProfile().getName(), sent.name());
            }
            case "sys" -> {
                if (!player.hasPermissions(1)) {
                    return;
                }
                String text = in.get("t").getAsString();
                if (text.length() > 4096) {
                    return;
                }
                out.addProperty("t", text);
                MinecraftTweak.LOGGER.info("[twEEk] {} deleted a system message", player.getGameProfile().getName());
            }
            case "all" -> {
                if (!player.hasPermissions(4)) {
                    return;
                }
                UUID target;
                try {
                    target = UUID.fromString(in.get("u").getAsString());
                } catch (RuntimeException e) {
                    return;
                }
                String name = "?";
                synchronized (SENT) {
                    for (Sent s : SENT.values()) {
                        if (s.sender().equals(target)) {
                            name = s.name();
                        }
                    }
                }
                out.addProperty("u", target.toString());
                out.addProperty("n", name);
                MinecraftTweak.LOGGER.info("[twEEk] {} deleted all chat messages from {}", player.getGameProfile().getName(), name);
            }
            default -> {
                return;
            }
        }
        byte[] bytes = out.toString().getBytes(StandardCharsets.UTF_8);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (DiceThrow.isModded(server, p)) {
                com.eeeeeeruki.minecrafttweak.network.ChatImageNetwork.sendData(p, ChatExtras.DATA_ID, 0, 1, bytes);
            }
        }
    }
}
