package com.eeeeeeruki.minecrafttweak.paper;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * メンション（mod 版の MentionParser・ServerChatHandler のサーバーで動く部分）。
 * @プレイヤー・@OP・@everyone（OP だけ）に色を付けて、メンションされた人に音とアクションバーで知らせる。
 * 返信と @ai（Call AI）は mod 版だけ。
 */
final class Mention implements Listener {
    private static final Pattern MENTION = Pattern.compile("(?<![A-Za-z0-9_])@([A-Za-z0-9_]{1,16})");

    private final TweakPlugin plugin;

    Mention(TweakPlugin plugin) {
        this.plugin = plugin;
    }

    private static boolean isOp(Player p) {
        return Ops.level(p) >= 2;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        if (!plugin.settings.on("mention")) {
            return;
        }
        Player sender = event.getPlayer();
        String raw = PlainTextComponentSerializer.plainText().serialize(event.originalMessage());
        Map<String, Player> byName = new HashMap<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            byName.put(p.getName().toLowerCase(Locale.ROOT), p);
        }
        boolean senderIsOp = isOp(sender);
        Map<Player, String> targets = new LinkedHashMap<>();
        TextComponent.Builder out = Component.text();
        Matcher m = MENTION.matcher(raw);
        int last = 0;
        boolean changed = false, denied = false;
        while (m.find()) {
            String lower = m.group(1).toLowerCase(Locale.ROOT);
            NamedTextColor color = null;
            String display = m.group();
            if (lower.equals("everyone")) {
                if (senderIsOp) {
                    color = NamedTextColor.GOLD;
                    display = "@everyone";
                    for (Player p : byName.values()) {
                        targets.putIfAbsent(p, "@everyone");
                    }
                } else {
                    denied = true;
                }
            } else if (lower.equals("op")) {
                color = NamedTextColor.GOLD;
                display = "@OP";
                for (Player p : byName.values()) {
                    if (isOp(p)) {
                        targets.putIfAbsent(p, "@OP");
                    }
                }
            } else {
                Player p = byName.get(lower);
                if (p != null) {
                    color = NamedTextColor.AQUA;
                    display = "@" + p.getName();
                    targets.put(p, "@" + p.getName());
                }
            }
            if (color != null) {
                if (m.start() > last) {
                    out.append(Component.text(raw.substring(last, m.start())));
                }
                out.append(Component.text(display, color));
                last = m.end();
                changed = true;
            }
        }
        targets.remove(sender);
        if (denied) {
            sender.sendMessage(Msg.t("minecrafttweak.mention.everyone_denied", "@everyone はOPのみ使用できます。", NamedTextColor.RED));
        }
        if (!changed) {
            return;
        }
        if (last < raw.length()) {
            out.append(Component.text(raw.substring(last)));
        }
        event.message(out.build());
        String from = sender.getName();
        Bukkit.getScheduler().runTask(plugin, () -> {
            for (Map.Entry<Player, String> e : targets.entrySet()) {
                Player p = e.getKey();
                if (!p.isOnline()) {
                    continue;
                }
                p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BELL, 1f, 1.2f);
                p.sendActionBar(Component.text(from + " があなたをメンションしました（" + e.getValue() + "）", NamedTextColor.AQUA));
            }
        });
    }
}
