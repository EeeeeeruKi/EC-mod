package com.eeeeeeruki.minecrafttweak.server;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;
import com.eeeeeeruki.minecrafttweak.feature.client.ChatImageFeature;
import com.eeeeeeruki.minecrafttweak.network.ChatImageNetwork;

import com.eeeeeeruki.minecrafttweak.legacy.Component;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.text.TextFormatting;
import net.minecraft.util.text.event.HoverEvent;
import java.io.ByteArrayOutputStream;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * チャットの画像のサーバー側。送られてきた画像ファイルを受け取って覚えておき、「[画像]」付きのメッセージを全員に流す。
 * 見る人から「この画像をください」と言われたら、覚えている画像を送る。
 * どれもサーバーのメインスレッドで動く。
 */
public final class ChatImageServer {
    /** 覚えておく画像の合計の大きさ（古いものから忘れる）。 */
    private static final long MAX_STORE = 32L * 1024 * 1024; // メモリの方針: 送られた画像はサーバーに 32MB までしか持たない

    private static final Map<UUID, Pending> PENDING = new HashMap<>();
    private static final LinkedHashMap<String, byte[]> STORE = new LinkedHashMap<>(16, 0.75f, true);
    private static long storeBytes;
    /** 画像がチャットに貼られたときに呼ばれる（Call AI など、ほかのmodとの連携用）。 */
    private static final java.util.List<java.util.function.BiConsumer<EntityPlayerMP, String>> LISTENERS =
            new java.util.concurrent.CopyOnWriteArrayList<>();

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

    private ChatImageServer() {
    }

    private static boolean enabled() {
        return ChatImageFeature.INSTANCE != null && ChatImageFeature.INSTANCE.isEnabled();
    }

    private static int maxBytes() {
        int kb = 1024;
        try {
            kb = ChatImageFeature.INSTANCE.maxUploadKb.get();
        } catch (Exception ignored) {
        }
        return kb * 1024;
    }

    public static void onUpload(EntityPlayerMP player, int index, int total, String caption, byte[] data) {
        if (caption.startsWith(ChatFileFormat.CAPTION)) {
            // 画像ではなく、添付ファイル
            ChatFileServer.onUpload(player, index, total, caption, data);
            return;
        }
        UUID uuid = player.getUniqueID();
        if (!enabled()) {
            if (index == 0) {
                com.eeeeeeruki.minecrafttweak.compat.Texts.sendSystem(player, Component.translatable("minecrafttweak.chat_images.server_off").withStyle(TextFormatting.RED));
            }
            return;
        }
        int max = maxBytes();
        if (index == 0) {
            PENDING.remove(uuid);
            if (total <= 0 || (long) (total - 1) * ChatImageNetwork.UPLOAD_CHUNK > max) {
                tooBig(player, max);
                return;
            }
            PENDING.put(uuid, new Pending(total, caption == null ? "" : caption));
        }
        Pending p = PENDING.get(uuid);
        if (p == null || index != p.next || total != p.total) {
            PENDING.remove(uuid);
            return;
        }
        p.out.write(data, 0, data.length);
        p.next++;
        if (p.out.size() > max) {
            PENDING.remove(uuid);
            tooBig(player, max);
            return;
        }
        if (p.next == p.total) {
            PENDING.remove(uuid);
            finish(player, p.caption, p.out.toByteArray());
        }
    }

    private static void tooBig(EntityPlayerMP player, int max) {
        com.eeeeeeruki.minecrafttweak.compat.Texts.sendSystem(player, Component.translatable("minecrafttweak.chat_images.server_too_big", max / 1024).withStyle(TextFormatting.RED));
    }

    private static void finish(EntityPlayerMP player, String caption, byte[] bytes) {
        if (!ChatImageFormat.supported(bytes)) {
            com.eeeeeeruki.minecrafttweak.compat.Texts.sendSystem(player, Component.translatable("minecrafttweak.chat_images.error.not_image").withStyle(TextFormatting.RED));
            return;
        }
        String id = ChatImageFormat.id(bytes);
        String text = caption.trim();
        if (text.length() > 256) {
            text = text.substring(0, 256);
        }
        Component body = text.isEmpty() ? Component.empty() : Component.literal(text + " ");
        body.append(imageTag(id));
        // ふつうのチャットと同じイベントを通す（ミュートなどで止められたら流さない）
        net.minecraft.util.text.ITextComponent message = net.minecraftforge.common.ForgeHooks.onServerChatEvent(player.connection,
                text.isEmpty() ? "[画像]" : text,
                Component.translatable("chat.type.text", Component.of(player.getDisplayName()), body).toVanilla());
        if (message == null) {
            return;
        }
        store(id, bytes);
        MinecraftServer server = player.getServer();
        if (server != null) {
            server.getPlayerList().sendMessage(message, false);
        }
        for (java.util.function.BiConsumer<EntityPlayerMP, String> l : LISTENERS) {
            try {
                l.accept(player, id);
            } catch (Throwable t) {
                MinecraftTweak.LOGGER.warn("minEcraft twEEk: chat image listener failed: {}", t.toString());
            }
        }
        MinecraftTweak.LOGGER.info("minEcraft twEEk: {} sent a chat image {} ({} bytes)", player.getName(), id, bytes.length);
    }

    /** チャットに入れる「[画像]」。このmodが入っていない人には、ただの文字に見える。 */
    public static Component imageTag(String id) {
        // 1.12.2 には「クリックでコピー」がないので、画像の番号は insertion（Shift+クリックで入る文字）に入れる
        Component tag = Component.literal("[画像]").withStyle(TextFormatting.AQUA);
        tag.getStyle().setInsertion(ChatImageFormat.TAG_PREFIX + id);
        tag.getStyle().setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                Component.literal("minEcraft twEEk image").toVanilla()));
        return tag;
    }

    private static void store(String id, byte[] bytes) {
        byte[] old = STORE.put(id, bytes);
        if (old != null) {
            storeBytes -= old.length;
        }
        storeBytes += bytes.length;
        Iterator<Map.Entry<String, byte[]>> it = STORE.entrySet().iterator();
        while (storeBytes > MAX_STORE && it.hasNext()) {
            Map.Entry<String, byte[]> e = it.next();
            if (e.getKey().equals(id)) {
                continue;
            }
            storeBytes -= e.getValue().length;
            it.remove();
        }
    }

    /**
     * ほかのmodとの連携用。画像がチャットに貼られるたびに (送った人, 画像の番号) で呼ばれる。サーバーのメインスレッドで呼ばれる。
     */
    public static void addListener(java.util.function.BiConsumer<EntityPlayerMP, String> listener) {
        if (listener != null) {
            LISTENERS.add(listener);
        }
    }

    /** ほかのmodとの連携用。覚えている画像ファイルの中身（もう忘れていたら null）。サーバーのメインスレッドで呼ぶ。 */
    public static byte[] getImage(String id) {
        return id == null ? null : STORE.get(id);
    }

    public static void onRequest(EntityPlayerMP player, String id) {
        if (com.eeeeeeruki.minecrafttweak.core.HostSettings.REQUEST_ID.equals(id)) {
            // 画像ではなく、ホストの設定をたずねられた（サーバーで動く機能を、ホストの設定に合わせるため）
            ChatImageNetwork.sendData(player, id, 0, 1, com.eeeeeeruki.minecrafttweak.core.HostSettings.build());
            return;
        }
        if (id.startsWith(ChatFileFormat.REQUEST_PREFIX)) {
            ChatFileServer.onRequest(player, id);
            return;
        }
        if (!ChatImageFormat.validId(id)) {
            return;
        }
        byte[] bytes = STORE.get(id);
        if (bytes == null) {
            ChatImageNetwork.sendData(player, id, 0, 0, new byte[0]);
            return;
        }
        int chunk = ChatImageNetwork.DATA_CHUNK;
        int total = Math.max(1, (bytes.length + chunk - 1) / chunk);
        for (int i = 0; i < total; i++) {
            int from = i * chunk;
            int to = Math.min(bytes.length, from + chunk);
            ChatImageNetwork.sendData(player, id, i, total, Arrays.copyOfRange(bytes, from, to));
        }
    }

    public static void onLogout(UUID uuid) {
        ChatFileServer.onLogout(uuid);
        PENDING.remove(uuid);
    }
}
