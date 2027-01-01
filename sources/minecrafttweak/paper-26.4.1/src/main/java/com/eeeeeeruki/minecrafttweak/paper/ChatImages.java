package com.eeeeeeruki.minecrafttweak.paper;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.io.ByteArrayOutputStream;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * チャットの画像のサーバー側（mod 版の ChatImageServer と同じ動き）。
 * 同じ通信路で、ホストの設定（@host）とメッセージの削除（@chatx）も受け取る。
 */
final class ChatImages {
    static final String TAG_PREFIX = "minecrafttweak:img:";
    /** 覚えておく画像の合計（古いものから忘れる） */
    private static final long MAX_STORE = 32L * 1024 * 1024;

    private final TweakPlugin plugin;
    private final Map<UUID, Pending> pending = new HashMap<>();
    private final LinkedHashMap<String, byte[]> store = new LinkedHashMap<>(16, 0.75f, true);
    private long storeBytes;

    private static final class Pending {
        final int total;
        final String caption;
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        int next;

        Pending(int total, String caption) {
            this.total = total;
            this.caption = caption;
        }
    }

    ChatImages(TweakPlugin plugin) {
        this.plugin = plugin;
    }

    void onUpload(Player player, int index, int total, String caption, byte[] data) {
        if ("@chatx".equals(caption)) {
            plugin.chatExtras.onRequest(player, data);
            return;
        }
        if ("@feedback".equals(caption)) {
            return; // 意見箱は Paper 版では受け取らない
        }
        if (caption.startsWith(ChatFiles.CAPTION)) {
            plugin.chatFiles.onUpload(player, index, total, caption, data);
            return;
        }
        UUID uuid = player.getUniqueId();
        if (!plugin.settings.on("chat_images")) {
            if (index == 0) {
                player.sendMessage(Msg.t("minecrafttweak.chat_images.server_off",
                        "このサーバーではチャットの画像がオフになっています。", NamedTextColor.RED));
            }
            return;
        }
        int max = plugin.settings.integer("chat_images", "max_upload_kb", 1024, 64, 4096) * 1024;
        if (index == 0) {
            pending.remove(uuid);
            if (total <= 0 || (long) (total - 1) * Net.UPLOAD_CHUNK > max) {
                tooBig(player, max);
                return;
            }
            pending.put(uuid, new Pending(total, caption == null ? "" : caption));
        }
        Pending p = pending.get(uuid);
        if (p == null || index != p.next || total != p.total) {
            pending.remove(uuid);
            return;
        }
        p.out.writeBytes(data);
        p.next++;
        if (p.out.size() > max) {
            pending.remove(uuid);
            tooBig(player, max);
            return;
        }
        if (p.next == p.total) {
            pending.remove(uuid);
            finish(player, p.caption, p.out.toByteArray());
        }
    }

    private void tooBig(Player player, int max) {
        player.sendMessage(Msg.t("minecrafttweak.chat_images.server_too_big",
                "画像が大きすぎます（このサーバーでは " + max / 1024 + "KB まで）。", NamedTextColor.RED,
                Component.text(max / 1024)));
    }

    private void finish(Player player, String caption, byte[] bytes) {
        String format = detect(bytes);
        if (format == null || format.equals("webp")) {
            player.sendMessage(Msg.t("minecrafttweak.chat_images.error.not_image",
                    "画像ファイルではありません。", NamedTextColor.RED));
            return;
        }
        String id = id(bytes);
        String text = caption.strip();
        if (text.length() > 256) {
            text = text.substring(0, 256);
        }
        Component said = ChatPipe.pass(player, text.isEmpty() ? "[画像]" : text);
        if (said == null) {
            return; // ミュートなどで止められた
        }
        put(id, bytes);
        Component body = (text.isEmpty() ? Component.empty() : said.append(Component.text(" "))).append(imageTag(id));
        Bukkit.broadcast(Component.translatable("chat.type.text", player.displayName(), body));
        plugin.getLogger().info(player.getName() + " がチャットの画像 " + id + " を送りました（" + bytes.length + " バイト）");
    }

    /** チャットに入れる「[画像]」。twEEk を入れていない人には、ただの文字に見える。 */
    static Component imageTag(String id) {
        return Component.text("[画像]", NamedTextColor.AQUA)
                .clickEvent(ClickEvent.copyToClipboard(TAG_PREFIX + id))
                .hoverEvent(HoverEvent.showText(Component.text("minEcraft twEEk image")));
    }

    private void put(String id, byte[] bytes) {
        byte[] old = store.put(id, bytes);
        if (old != null) {
            storeBytes -= old.length;
        }
        storeBytes += bytes.length;
        Iterator<Map.Entry<String, byte[]>> it = store.entrySet().iterator();
        while (storeBytes > MAX_STORE && it.hasNext()) {
            Map.Entry<String, byte[]> e = it.next();
            if (e.getKey().equals(id)) {
                continue;
            }
            storeBytes -= e.getValue().length;
            it.remove();
        }
    }

    void onRequest(Player player, String id) {
        if ("@host".equals(id)) {
            // 画像ではなく、ホストの設定をたずねられた（この人は twEEk を入れている）
            Net.MODDED.add(player.getUniqueId());
            plugin.net.sendData(player, id, 0, 1, plugin.settings.hostSettings());
            return;
        }
        if (id.startsWith(ChatFiles.REQUEST_PREFIX)) {
            plugin.chatFiles.onRequest(player, id);
            return;
        }
        if (!validId(id)) {
            return;
        }
        byte[] bytes = store.get(id);
        if (bytes == null) {
            plugin.net.sendData(player, id, 0, 0, new byte[0]);
            return;
        }
        int chunk = Net.DATA_CHUNK;
        int total = Math.max(1, (bytes.length + chunk - 1) / chunk);
        for (int i = 0; i < total; i++) {
            int from = i * chunk;
            int to = Math.min(bytes.length, from + chunk);
            plugin.net.sendData(player, id, i, total, Arrays.copyOfRange(bytes, from, to));
        }
    }

    void onLogout(UUID uuid) {
        pending.remove(uuid);
    }

    static String detect(byte[] b) {
        if (b == null || b.length < 12) {
            return null;
        }
        if ((b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') {
            return "png";
        }
        if ((b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8) {
            return "jpeg";
        }
        if (b[0] == 'G' && b[1] == 'I' && b[2] == 'F') {
            return "gif";
        }
        if (b[0] == 'B' && b[1] == 'M') {
            return "bmp";
        }
        if (b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F' && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') {
            return "webp";
        }
        return null;
    }

    static String id(byte[] b) {
        try {
            byte[] h = MessageDigest.getInstance("SHA-1").digest(b);
            return HexFormat.of().formatHex(h).substring(0, 20);
        } catch (Exception e) {
            return Integer.toHexString(Arrays.hashCode(b));
        }
    }

    static boolean validId(String id) {
        return id != null && id.length() >= 4 && id.length() <= 40 && id.chars().allMatch(c -> (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f'));
    }
}
