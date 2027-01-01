package com.eeeeeeruki.minecrafttweak.paper;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** 長いチャット・コマンドのサーバー側（mod 版の LongChatServer と同じ動き）。 */
final class LongChat {
    private final TweakPlugin plugin;
    private final Map<UUID, Long> last = new HashMap<>();

    LongChat(TweakPlugin plugin) {
        this.plugin = plugin;
    }

    void onMessage(Player player, boolean command, String text) {
        // 「§」の入った文は、長いチャットがオフでも256文字までなら受け取る（セクションの有効化）
        boolean longChat = plugin.settings.on("longer_chat");
        boolean section = plugin.settings.on("section_codes");
        if (!longChat && !(section && text.indexOf('§') >= 0)) {
            player.sendMessage(Msg.t("minecrafttweak.longer_chat.server_off",
                    "このサーバーでは長いチャットがオフになっています。", NamedTextColor.RED));
            return;
        }
        int max = longChat ? plugin.settings.integer("longer_chat", "max_length", 2048, 256, 8000) : 256;
        if (text.length() > max) {
            player.sendMessage(Msg.t("minecrafttweak.longer_chat.too_long",
                    "長すぎます（このサーバーでは " + max + " 文字まで）。", NamedTextColor.RED, Component.text(max)));
            return;
        }
        long now = System.currentTimeMillis();
        Long prev = last.get(player.getUniqueId());
        if (prev != null && now - prev < 500) {
            player.sendMessage(Msg.t("minecrafttweak.longer_chat.wait", "少し待ってから送ってください。", NamedTextColor.RED));
            return;
        }
        last.put(player.getUniqueId(), now);
        if (command) {
            String cmd = text.startsWith("/") ? text.substring(1) : text;
            if (!section) {
                cmd = cmd.replaceAll("§.?", "");
            }
            plugin.getLogger().info(player.getName() + " が長いコマンドを実行しました（" + cmd.length() + " 文字）");
            player.performCommand(cmd);
            return;
        }
        String clean = clean(text, section);
        if (clean.isBlank()) {
            return;
        }
        Component said = ChatPipe.pass(player, clean); // ダイスボットやメンションにも、ここから届く
        if (said != null) {
            Bukkit.broadcast(Component.translatable("chat.type.text", player.displayName(), said));
        }
    }

    private static String clean(String text, boolean section) {
        StringBuilder sb = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= ' ' && c != 127 && (c != '§' || section)) {
                sb.append(c);
            }
        }
        return sb.toString().strip();
    }

    void onLogout(UUID uuid) {
        last.remove(uuid);
    }
}
