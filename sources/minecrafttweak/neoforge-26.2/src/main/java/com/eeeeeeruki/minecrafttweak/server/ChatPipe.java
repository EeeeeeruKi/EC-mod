package com.eeeeeeruki.minecrafttweak.server;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;

/**
 * 画像や長い文を流す前に、ふつうのチャットと同じ「チャットが送られた」イベントを通す。
 * ミュートや検閲のmodが止めたら流さず、文を変えたら変えたあとの文で流す。
 */
public final class ChatPipe {
    private ChatPipe() {
    }

    /**
     * みんなに流す「<名前> 文」を作る。止められたら null。tail は文の後ろに付けるもの（画像の「[画像]」など。なければ null）。
     */
    public static Component line(ServerPlayer player, String text, Component tail) {
        boolean empty = text.isEmpty() && tail != null;
        String raw = empty ? tail.getString() : text;
        Component plain = Component.literal(raw);
        Component said = said(player, raw, plain);
        if (said == null) {
            return null;
        }
        Component body = empty && said == plain ? tail : tail == null ? said : said.copy().append(" ").append(tail);
        return Component.translatable("chat.type.text", player.getDisplayName(), body);
    }

    private static Component said(ServerPlayer player, String raw, Component plain) {
        net.neoforged.neoforge.event.ServerChatEvent event = new net.neoforged.neoforge.event.ServerChatEvent(player, raw, plain);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(event);
        return event.isCanceled() ? null : event.getMessage();
    }
}
