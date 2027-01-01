package com.eeeeeeruki.minecrafttweak.server;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;
import com.eeeeeeruki.minecrafttweak.feature.client.ChatFileFeature;
import com.eeeeeeruki.minecrafttweak.network.ChatImageNetwork;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.io.File;
import java.util.UUID;

/**
 * チャットのファイル添付のサーバー側。受け取った分から順にディスクへ書き、そろったら「[ファイル: 名前]」付きのメッセージを全員に流す。
 * 見る人が確認して「保存する」を押したら、少しずつ送る。置き場はゲームのフォルダの minecrafttweak-files（立ち上げ直すと空になる）。
 * どれもサーバーのメインスレッドで動く。
 */
public final class ChatFileServer {
    private static ChatFileStore files;
    private static Object owner;

    private ChatFileServer() {
    }

    private static boolean enabled() {
        return ChatFileFeature.INSTANCE != null && ChatFileFeature.INSTANCE.isEnabled();
    }

    private static long maxBytes() {
        int kb = 2048;
        try {
            kb = ChatFileFeature.INSTANCE.maxFileKb.get();
        } catch (Exception ignored) {
        }
        return kb * 1024L;
    }

    private static ChatFileStore store(ServerPlayer player) {
        Object server = player.getServer();
        if (files == null || owner != server) {
            owner = server;
            files = new ChatFileStore(new File(com.eeeeeeruki.minecrafttweak.core.Feedback.configDir().toAbsolutePath().getParent().toFile(),
                    "minecrafttweak-files"));
        }
        return files;
    }

    private static void ack(ServerPlayer player, int next, int total) {
        ChatImageNetwork.sendData(player, ChatFileFormat.ACK_ID, next, total, new byte[0]);
    }

    public static void onUpload(ServerPlayer player, int index, int total, String caption, byte[] data) {
        UUID uuid = player.getUUID();
        ChatFileStore store = store(player);
        if (ChatFileFormat.CANCEL.equals(caption)) {
            store.abort(uuid);
            return;
        }
        boolean begin = ChatFileFormat.BEGIN.equals(caption);
        if (!enabled()) {
            store.abort(uuid);
            if (begin) {
                com.eeeeeeruki.minecrafttweak.compat.Texts.sendSystem(player, new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.chat_files.server_off").withStyle(ChatFormatting.RED));
                ack(player, -1, total);
            }
            return;
        }
        long max = maxBytes();
        if (begin) {
            ChatFileStore.Error error = store.begin(uuid, total, ChatFileFormat.readHeader(data), max);
            if (error == ChatFileStore.Error.TOO_BIG) {
                com.eeeeeeruki.minecrafttweak.compat.Texts.sendSystem(player, new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.chat_files.server_too_big", ChatFileFormat.size(max)).withStyle(ChatFormatting.RED));
            } else if (error == ChatFileStore.Error.NO_SPACE) {
                com.eeeeeeruki.minecrafttweak.compat.Texts.sendSystem(player, new net.minecraft.network.chat.TranslatableComponent("minecrafttweak.chat_files.server_no_space").withStyle(ChatFormatting.RED));
            }
            ack(player, error == null ? 0 : -1, total);
            return;
        }
        if (!ChatFileFormat.CHUNK.equals(caption) || !store.uploading(uuid)) {
            return;
        }
        ChatFileStore.Received got = store.chunk(uuid, index, data);
        if (got == null) {
            ack(player, -1, total);
            return;
        }
        if (got.entry != null) {
            ack(player, got.total, got.total);
            finish(player, store, got.entry, got.text);
        } else if (got.next % ChatFileFormat.UP_ACK_EVERY == 0) {
            ack(player, got.next, got.total);
        }
    }

    private static void finish(ServerPlayer player, ChatFileStore store, ChatFileStore.Entry entry, String said) {
        String text = said.strip();
        if (text.length() > 256) {
            text = text.substring(0, 256);
        }
        Component message = ChatPipe.line(player, text, fileTag(entry.id, entry.name, entry.size));
        if (message == null) {
            store.remove(entry.id);
            return; // ミュートなどで止められた
        }
        MinecraftServer server = player.getServer();
        if (server != null) {
            server.getPlayerList().broadcastMessage(message, net.minecraft.network.chat.ChatType.SYSTEM, net.minecraft.Util.NIL_UUID);
        }
        MinecraftTweak.LOGGER.info("minEcraft twEEk: {} sent a chat file {} \"{}\" ({} bytes)",
                player.getName().getString(), entry.id, entry.name, entry.size);
    }

    /** チャットに入れる「[ファイル: 名前 大きさ]」。このmodが入っていない人には、ただの文字に見える。 */
    private static Component fileTag(String id, String name, long size) {
        return new net.minecraft.network.chat.TextComponent("[ファイル: " + name + " " + ChatFileFormat.size(size) + "]").withStyle(s -> s.withColor(ChatFormatting.AQUA)
                .withClickEvent(new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, ChatFileFormat.TAG_PREFIX + id))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, new net.minecraft.network.chat.TextComponent("minEcraft twEEk file"))));
    }

    public static void onRequest(ServerPlayer player, String request) {
        String rest = request.substring(ChatFileFormat.REQUEST_PREFIX.length());
        int colon = rest.indexOf(':');
        String id = colon < 0 ? rest : rest.substring(0, colon);
        if (!enabled() || !ChatImageFormat.validId(id)) {
            return;
        }
        ChatFileStore store = store(player);
        ChatFileStore.Entry entry = store.find(id);
        String reply = ChatFileFormat.REQUEST_PREFIX + id;
        if (entry == null) {
            ChatImageNetwork.sendData(player, reply, 0, 0, new byte[0]);
            return;
        }
        int total = ChatFileFormat.chunks(entry.size, ChatFileFormat.DOWN_CHUNK);
        if (colon < 0) {
            // index には「1回の頼みで送る数」を入れる（サーバーごとに1個の大きさが違うため）
            ChatImageNetwork.sendData(player, reply, ChatFileFormat.DOWN_WINDOW, total, ChatFileFormat.packInfo(entry.name, entry.size));
            return;
        }
        int from;
        try {
            from = Integer.parseInt(rest.substring(colon + 1));
        } catch (NumberFormatException e) {
            return;
        }
        for (int i = Math.max(0, from); i < total && i < from + ChatFileFormat.DOWN_WINDOW; i++) {
            byte[] bytes = store.read(entry, i);
            if (bytes == null) {
                ChatImageNetwork.sendData(player, reply, 0, 0, new byte[0]);
                return;
            }
            ChatImageNetwork.sendData(player, reply + ":d", i, total, bytes);
        }
    }

    public static void onLogout(UUID uuid) {
        if (files != null) {
            files.abort(uuid);
        }
    }
}
