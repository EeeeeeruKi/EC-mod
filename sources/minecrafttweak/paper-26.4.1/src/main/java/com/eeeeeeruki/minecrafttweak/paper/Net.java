package com.eeeeeeruki.minecrafttweak.paper;

import org.bukkit.entity.Player;
import org.bukkit.plugin.messaging.PluginMessageListener;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * twEEk（mod 版）と同じ通信路でやりとりする。
 * - minecrafttweak:chat_image_upload（プレイヤー → サーバー）: 画像・ホストの設定以外の用事にも、見出し（caption）で使い分けて使う
 * - minecrafttweak:chat_image_request（プレイヤー → サーバー）: 画像をください / 「@host」ならホストの設定をください
 * - minecrafttweak:chat_image_data（サーバー → プレイヤー）: 画像 / ホストの設定 / ダイス（@dice）/ メッセージの削除（@chatx）
 * - minecrafttweak:long_chat（プレイヤー → サーバー）: 長いチャット・コマンド
 */
final class Net implements PluginMessageListener {
    static final String UPLOAD = "minecrafttweak:chat_image_upload";
    static final String REQUEST = "minecrafttweak:chat_image_request";
    static final String DATA = "minecrafttweak:chat_image_data";
    static final String LONG_CHAT = "minecrafttweak:long_chat";
    /** 1回で送るデータの大きさ（Bukkit の通信の上限より小さく） */
    static final int DATA_CHUNK = 30000;
    static final int UPLOAD_CHUNK = 30000;

    /** twEEk を入れているプレイヤー（ホストの設定をたずねてきた人） */
    static final Set<UUID> MODDED = Collections.synchronizedSet(new HashSet<>());

    private final TweakPlugin plugin;

    Net(TweakPlugin plugin) {
        this.plugin = plugin;
    }

    void register() {
        var m = plugin.getServer().getMessenger();
        m.registerIncomingPluginChannel(plugin, UPLOAD, this);
        m.registerIncomingPluginChannel(plugin, REQUEST, this);
        m.registerIncomingPluginChannel(plugin, LONG_CHAT, this);
        m.registerOutgoingPluginChannel(plugin, DATA);
    }

    static boolean modded(Player p) {
        return MODDED.contains(p.getUniqueId());
    }

    @Override
    public void onPluginMessageReceived(String channel, Player player, byte[] message) {
        try {
            Buf buf = new Buf(message);
            switch (channel) {
                case UPLOAD -> {
                    int index = buf.readVarInt();
                    int total = buf.readVarInt();
                    String caption = buf.readUtf(256);
                    byte[] data = buf.readByteArray(UPLOAD_CHUNK);
                    plugin.chatImages.onUpload(player, index, total, caption, data);
                }
                case REQUEST -> plugin.chatImages.onRequest(player, buf.readUtf(40));
                case LONG_CHAT -> {
                    boolean command = buf.readBoolean();
                    String text = buf.readUtf(8000);
                    plugin.longChat.onMessage(player, command, text);
                }
                default -> {
                }
            }
        } catch (RuntimeException e) {
            plugin.getLogger().fine("bad message from " + player.getName() + " on " + channel + ": " + e);
        }
    }

    /** サーバー → プレイヤー（id には画像の番号か、@host・@dice・@chatx などの印を入れる）。 */
    void sendData(Player p, String id, int index, int total, byte[] data) {
        byte[] bytes = new Buf.Writer().utf(id).varInt(index).varInt(total).bytes(data).toBytes();
        p.sendPluginMessage(plugin, DATA, bytes);
    }
}
