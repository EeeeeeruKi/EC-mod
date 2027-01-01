package com.eeeeeeruki.minecrafttweak.paper;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.chat.SignedMessage;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * チャットの追加機能のサーバー側（メッセージの削除。mod 版の ChatExtrasServer と同じ動き）。
 * - 自分のメッセージは誰でも消せる。ほかの人のメッセージとシステムメッセージは OP レベル 1 から。
 * - その人のメッセージをすべて消すのは OP レベル 4 だけ。
 * twEEk を入れている人には「[〇〇のメッセージは削除されました]」になるように知らせ、
 * 入れていない人にも、署名付きのメッセージならバニラのしくみで消す。ログは書きかえない。
 * あわせて、太字・斜体・「-# 」・URL のリンクは、サーバーで文を書きかえる（twEEk を入れていない人にも出る）。
 */
final class ChatExtras implements Listener {
    private static final String F = "chat_extras";
    private static final int KEEP = 1000;

    private record Sent(UUID sender, String name, SignedMessage.Signature signature) {
    }

    private final TweakPlugin plugin;
    private final Map<String, Sent> sent = Collections.synchronizedMap(new LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Sent> eldest) {
            return size() > KEEP;
        }
    });

    ChatExtras(TweakPlugin plugin) {
        this.plugin = plugin;
    }

    static String key(UUID sender, long salt, long time) {
        return sender + ":" + salt + ":" + time;
    }

    /** 見分け（送った人:salt:時刻）から送った人を取り出す。形が違えば null。 */
    static UUID ownerOf(String key) {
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

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        if (!plugin.settings.menu()) {
            return;
        }
        SignedMessage m = event.signedMessage();
        UUID sender = event.getPlayer().getUniqueId();
        sent.put(key(sender, m.salt(), m.timestamp().toEpochMilli()), new Sent(sender, event.getPlayer().getName(), m.signature()));
    }

    /**
     * 太字・斜体・「-# 」・URL（サーバーで書きかえるので、twEEk を入れていない人の画面にも出る）。
     * メンションの色付け（HIGH）のあとに、できあがった文に対してかける。
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onFormat(AsyncChatEvent event) {
        if (!plugin.settings.on(F)) {
            return;
        }
        boolean markdown = plugin.settings.bool(F, "markdown", true);
        boolean links = plugin.settings.bool(F, "links", true);
        if (!markdown && !links) {
            return;
        }
        try {
            event.message(ChatFormat.transform(event.message(), markdown, links));
        } catch (RuntimeException ignored) {
            // 書きかえに失敗したら、そのまま流す
        }
    }

    /** twEEk を入れている人から「消して」が届いた（メインスレッド）。 */
    void onRequest(Player player, byte[] data) {
        if (!plugin.settings.menu()) {
            return;
        }
        JsonObject in;
        try {
            in = JsonParser.parseString(new String(data, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (RuntimeException e) {
            return;
        }
        String op = in.has("op") ? in.get("op").getAsString() : "";
        int level = Ops.level(player);
        JsonObject out = new JsonObject();
        out.addProperty("op", op);
        switch (op) {
            case "del" -> {
                String key = in.get("k").getAsString();
                Sent s = sent.get(key);
                UUID owner = s != null ? s.sender() : ownerOf(key);
                if (owner == null || (!player.getUniqueId().equals(owner) && level < 1)) {
                    return;
                }
                String name = s != null ? s.name() : "?";
                if (s == null) {
                    Player online = plugin.getServer().getPlayer(owner);
                    if (online != null) {
                        name = online.getName();
                    }
                }
                out.addProperty("k", key);
                out.addProperty("n", name);
                if (s != null) {
                    deleteVanilla(s);
                }
                plugin.getLogger().info(player.getName() + " が " + name + " のメッセージを削除しました");
            }
            case "sys" -> {
                String text = in.get("t").getAsString();
                if (level < 1 || text.length() > 4096) {
                    return;
                }
                out.addProperty("t", text);
                plugin.getLogger().info(player.getName() + " がシステムメッセージを削除しました");
            }
            case "all" -> {
                if (level < 4) {
                    return;
                }
                UUID target;
                try {
                    target = UUID.fromString(in.get("u").getAsString());
                } catch (RuntimeException e) {
                    return;
                }
                String name = "?";
                synchronized (sent) {
                    for (Sent s : sent.values()) {
                        if (s.sender().equals(target)) {
                            name = s.name();
                            deleteVanilla(s);
                        }
                    }
                }
                out.addProperty("u", target.toString());
                out.addProperty("n", name);
                plugin.getLogger().info(player.getName() + " が " + name + " のメッセージをすべて削除しました");
            }
            default -> {
                return;
            }
        }
        byte[] bytes = out.toString().getBytes(StandardCharsets.UTF_8);
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (Net.modded(p)) {
                plugin.net.sendData(p, "@chatx", 0, 1, bytes);
            }
        }
    }

    /** twEEk を入れていない人には、バニラの「このメッセージは削除されました」で消す（署名があるときだけ）。 */
    private void deleteVanilla(Sent s) {
        if (s.signature() == null) {
            return;
        }
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!Net.modded(p)) {
                p.deleteMessage(s.signature());
            }
        }
    }
}
