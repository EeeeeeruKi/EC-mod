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
        Component plain = new net.minecraft.network.chat.TextComponent(raw);
        // 1.19 より前: イベントには「<名前> 文」の形で渡す決まり
        MutableComponent full = new net.minecraft.network.chat.TranslatableComponent("chat.type.text", player.getDisplayName(), empty ? tail : plain);
        net.minecraftforge.event.ServerChatEvent event = new net.minecraftforge.event.ServerChatEvent(player, raw, full);
        if (net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(event)) {
            return null;
        }
        Component said = event.getComponent();
        return said == null || empty || tail == null ? said : said.copy().append(" ").append(tail);
    }

}
