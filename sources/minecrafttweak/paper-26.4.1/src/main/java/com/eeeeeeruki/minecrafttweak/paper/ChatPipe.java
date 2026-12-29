package com.eeeeeeruki.minecrafttweak.paper;

import io.papermc.paper.chat.ChatRenderer;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.chat.SignedMessage;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.player.AsyncPlayerChatEvent;

import java.util.HashSet;
import java.util.Set;

/** 画像や長い文を流す前に、ふつうのチャットと同じイベントを通す（ミュートや検閲のプラグインに止めてもらうため）。 */
final class ChatPipe {
    private ChatPipe() {
    }

    /** みんなに流してよい文（変えられていたら、変えたあとの文）。止められたら null。メインスレッドで呼ぶ。 */
    @SuppressWarnings({"deprecation", "UnstableApiUsage"})
    static Component pass(Player player, String text) {
        // 古い形のイベントだけを見るプラグインもあるので、Paper と同じように両方を通す
        AsyncPlayerChatEvent old = new AsyncPlayerChatEvent(false, player, text, new HashSet<>(Bukkit.getOnlinePlayers()));
        Bukkit.getPluginManager().callEvent(old);
        if (old.isCancelled()) {
            return null;
        }
        String said = old.getMessage();
        Component message = Component.text(said);
        Set<Audience> viewers = new HashSet<>(Bukkit.getOnlinePlayers());
        AsyncChatEvent event = new AsyncChatEvent(false, player, viewers, ChatRenderer.defaultRenderer(), message, message,
                SignedMessage.system(said, message));
        Bukkit.getPluginManager().callEvent(event);
        return event.isCancelled() ? null : event.message();
    }
}
