package com.eeeeeeruki.minecrafttweak.paper;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.io.File;
import java.util.UUID;

/**
 * チャットのファイル添付のサーバー側（mod 版の ChatFileServer と同じ動き）。
 * 受け取った分から順にプラグインのフォルダの files に置く（止めると消える）。
 */
final class ChatFiles {
    static final String CAPTION = ChatFileFormat.CAPTION;
    static final String REQUEST_PREFIX = ChatFileFormat.REQUEST_PREFIX;
    /** プラグインからの1回の通信は 32KB までなので、小さく分けて、一度に多めに送る。 */
    private static final int DOWN_CHUNK = Net.DATA_CHUNK;
    private static final int DOWN_WINDOW = 32;

    private final TweakPlugin plugin;
    private ChatFileStore files;

    ChatFiles(TweakPlugin plugin) {
        this.plugin = plugin;
    }

    private ChatFileStore store() {
        if (files == null) {
            files = new ChatFileStore(new File(plugin.getDataFolder(), "files"), DOWN_CHUNK);
        }
        return files;
    }

    private long maxBytes() {
        return plugin.settings.integer("chat_files", "max_file_kb", 2048, 64, ChatFileFormat.MAX_KB) * 1024L;
    }

    private void ack(Player player, int next, int total) {
        plugin.net.sendData(player, ChatFileFormat.ACK_ID, next, total, new byte[0]);
    }

    void onUpload(Player player, int index, int total, String caption, byte[] data) {
        UUID uuid = player.getUniqueId();
        if (ChatFileFormat.CANCEL.equals(caption)) {
            store().abort(uuid);
            return;
        }
        boolean begin = ChatFileFormat.BEGIN.equals(caption);
        if (!plugin.settings.on("chat_files")) {
            store().abort(uuid);
            if (begin) {
                player.sendMessage(Msg.t("minecrafttweak.chat_files.server_off",
                        "このサーバーではチャットのファイル添付がオフになっています。", NamedTextColor.RED));
                ack(player, -1, total);
            }
            return;
        }
        long max = maxBytes();
        if (begin) {
            ChatFileStore.Error error = store().begin(uuid, total, ChatFileFormat.readHeader(data), max);
            if (error == ChatFileStore.Error.TOO_BIG) {
                player.sendMessage(Msg.t("minecrafttweak.chat_files.server_too_big",
                        "ファイルが大きすぎます（このサーバーでは" + ChatFileFormat.size(max) + "まで）。", NamedTextColor.RED,
                        Component.text(ChatFileFormat.size(max))));
            } else if (error == ChatFileStore.Error.NO_SPACE) {
                player.sendMessage(Msg.t("minecrafttweak.chat_files.server_no_space",
                        "サーバーの空き容量が足りないため、送れませんでした。", NamedTextColor.RED));
            }
            ack(player, error == null ? 0 : -1, total);
            return;
        }
        if (!ChatFileFormat.CHUNK.equals(caption) || !store().uploading(uuid)) {
            return;
        }
        ChatFileStore.Received got = store().chunk(uuid, index, data);
        if (got == null) {
            ack(player, -1, total);
            return;
        }
        if (got.entry != null) {
            ack(player, got.total, got.total);
            finish(player, got.entry, got.text);
        } else if (got.next % ChatFileFormat.UP_ACK_EVERY == 0) {
            ack(player, got.next, got.total);
        }
    }

    private void finish(Player player, ChatFileStore.Entry entry, String written) {
        String text = written.strip();
        if (text.length() > 256) {
            text = text.substring(0, 256);
        }
        Component said = ChatPipe.pass(player, text.isEmpty() ? "[ファイル] " + entry.name : text);
        if (said == null) {
            store().remove(entry.id);
            return; // ミュートなどで止められた
        }
        Component tag = Component.text("[ファイル: " + entry.name + " " + ChatFileFormat.size(entry.size) + "]", NamedTextColor.AQUA)
                .clickEvent(ClickEvent.copyToClipboard(ChatFileFormat.TAG_PREFIX + entry.id))
                .hoverEvent(HoverEvent.showText(Component.text("minEcraft twEEk file")));
        Component body = (text.isEmpty() ? Component.empty() : said.append(Component.text(" "))).append(tag);
        Bukkit.broadcast(Component.translatable("chat.type.text", player.displayName(), body));
        plugin.getLogger().info(player.getName() + " がチャットのファイル " + entry.id + " \"" + entry.name + "\" を送りました（" + entry.size + " バイト）");
    }

    void onRequest(Player player, String request) {
        String rest = request.substring(ChatFileFormat.REQUEST_PREFIX.length());
        int colon = rest.indexOf(':');
        String id = colon < 0 ? rest : rest.substring(0, colon);
        if (!plugin.settings.on("chat_files") || !ChatImages.validId(id)) {
            return;
        }
        ChatFileStore.Entry entry = store().find(id);
        String reply = ChatFileFormat.REQUEST_PREFIX + id;
        if (entry == null) {
            plugin.net.sendData(player, reply, 0, 0, new byte[0]);
            return;
        }
        int total = ChatFileFormat.chunks(entry.size, DOWN_CHUNK);
        if (colon < 0) {
            plugin.net.sendData(player, reply, DOWN_WINDOW, total, ChatFileFormat.packInfo(entry.name, entry.size));
            return;
        }
        int from;
        try {
            from = Integer.parseInt(rest.substring(colon + 1));
        } catch (NumberFormatException e) {
            return;
        }
        for (int i = Math.max(0, from); i < total && i < from + DOWN_WINDOW; i++) {
            byte[] bytes = store().read(entry, i);
            if (bytes == null) {
                plugin.net.sendData(player, reply, 0, 0, new byte[0]);
                return;
            }
            plugin.net.sendData(player, reply + ":d", i, total, bytes);
        }
    }

    void onLogout(UUID uuid) {
        if (files != null) {
            files.abort(uuid);
        }
    }

    void shutdown() {
        if (files != null) {
            files.clear();
        }
    }
}
