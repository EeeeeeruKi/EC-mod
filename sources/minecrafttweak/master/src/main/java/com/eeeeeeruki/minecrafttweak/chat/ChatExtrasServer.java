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
        // メニューをオフにしているサーバーでは、削除も受け付けない（画像やファイルだけを使う時に、削除まで増えないように）
        return ChatExtrasFeature.INSTANCE != null && ChatExtrasFeature.INSTANCE.isEnabledLocally()
                && ChatExtrasFeature.INSTANCE.menu.get();
    }

    public static void remember(PlayerChatMessage message, ServerPlayer sender, ChatType.Bound bound) {
        if (!enabled() || message == null) {
            return;
        }
        try {
            String name = sender != null ? nameOf(sender) : bound.name().getString();
            SENT.put(ChatKeys.key(message), new Sent(ChatKeys.sender(message), name));
        } catch (Throwable e) {
            // 覚えられなくても、チャットそのものは必ず流す
            MinecraftTweak.LOGGER.warn("[twEEk] Could not remember a chat message for deletion: {}", e.toString());
        }
    }

    private static String nameOf(ServerPlayer p) {
//#if MC>=12109
        return p.getGameProfile().name();
//#else
        return p.getGameProfile().getName();
//#endif
    }

    /** OP レベル 1 以上か（level=1）、4 か（level=4）。26.x は権限の書き方が変わった。 */
    private static boolean hasLevel(ServerPlayer p, int level) {
//#if MC>=260400
        return p.permissions().hasPermission(level >= 4
                ? net.minecraft.server.permissions.Permissions.COMMANDS_OWNER
                : net.minecraft.server.permissions.Permissions.COMMANDS_MODERATOR);
//#else
        return p.hasPermissions(level);
//#endif
    }

    /** 見分け（送った人:salt:時刻）から送った人を取り出す。形が違えば null。 */
    private static UUID ownerOf(String key) {
        if (key == null || key.length() > 128) {
            return null;
        }
        int c = key.indexOf(':');
        if (c <= 0 || key.indexOf(':', c + 1) < 0) {
            return null;
        }
        try {
            return UUID.fromString(key.substring(0, c));
        } catch (RuntimeException e) {
            return null;
        }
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
                    // 覚えていない（古い・別の経路で流れた）メッセージは、見分けの頭に入っている送った人で判断する
                    UUID owner = ownerOf(key);
                    if (owner == null) {
                        return;
                    }
                    ServerPlayer online = server.getPlayerList().getPlayer(owner);
                    sent = new Sent(owner, online != null ? nameOf(online) : "?");
                }
                if (!player.getUUID().equals(sent.sender()) && !hasLevel(player, 1)) {
                    return;
                }
                out.addProperty("k", key);
                out.addProperty("n", sent.name());
                MinecraftTweak.LOGGER.info("[twEEk] {} deleted a chat message from {}", nameOf(player), sent.name());
            }
            case "sys" -> {
                String text = in.get("t").getAsString();
                // OP（レベル1以上）か、システムメッセージとして届いた自分のチャット（「<自分の名前> 本文」）なら消せる
                boolean own = text.startsWith("<" + nameOf(player) + "> ");
                if (!hasLevel(player, 1) && !own) {
                    return;
                }
                if (text.length() > 4096) {
                    return;
                }
                out.addProperty("t", text);
                MinecraftTweak.LOGGER.info("[twEEk] {} deleted a system message", nameOf(player));
            }
            case "all" -> {
                if (!hasLevel(player, 4)) {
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
                MinecraftTweak.LOGGER.info("[twEEk] {} deleted all chat messages from {}", nameOf(player), name);
            }
            default -> {
                return;
            }
        }
        byte[] bytes = out.toString().getBytes(StandardCharsets.UTF_8);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (DiceThrow.isModded(server, p)) {
                com.eeeeeeruki.minecrafttweak.network.ChatImageNetwork.sendData(p, ChatKeys.DATA_ID, 0, 1, bytes);
            }
        }
    }
}
