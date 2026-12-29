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
//#if FORGE and MC<11900
        // 1.19 より前: イベントには「<名前> 文」の形で渡す決まり
        MutableComponent full = Component.translatable("chat.type.text", player.getDisplayName(), empty ? tail : plain);
        net.minecraftforge.event.ServerChatEvent event = new net.minecraftforge.event.ServerChatEvent(player, raw, full);
        if (net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(event)) {
            return null;
        }
        Component said = event.getComponent();
        return said == null || empty || tail == null ? said : said.copy().append(" ").append(tail);
//#else
        Component said = said(player, raw, plain);
        if (said == null) {
            return null;
        }
        Component body = empty && said == plain ? tail : tail == null ? said : said.copy().append(" ").append(tail);
        return Component.translatable("chat.type.text", player.getDisplayName(), body);
//#endif
    }

//#if NEOFORGE
    private static Component said(ServerPlayer player, String raw, Component plain) {
        net.neoforged.neoforge.event.ServerChatEvent event = new net.neoforged.neoforge.event.ServerChatEvent(player, raw, plain);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(event);
        return event.isCanceled() ? null : event.getMessage();
    }
//#elif FEB7
    private static Component said(ServerPlayer player, String raw, Component plain) {
        net.minecraftforge.event.ServerChatEvent event = new net.minecraftforge.event.ServerChatEvent(player, raw, plain);
        return net.minecraftforge.event.ServerChatEvent.BUS.post(event) ? null : event.getMessage();
    }
//#elif FORGE and MC>=11900 and MC<11903
    private static Component said(ServerPlayer player, String raw, Component plain) {
        // 1.19.2 は、打っている途中の「プレビュー」と、送った後の「Submitted」に分かれている
        net.minecraftforge.event.ServerChatEvent event = new net.minecraftforge.event.ServerChatEvent.Submitted(player, raw, plain, true);
        return net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(event) ? null : event.getMessage();
    }
//#elif FORGE and MC>=11900
    private static Component said(ServerPlayer player, String raw, Component plain) {
        net.minecraftforge.event.ServerChatEvent event = new net.minecraftforge.event.ServerChatEvent(player, raw, plain);
        return net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(event) ? null : event.getMessage();
    }
//#elif FABRIC and MC>=11903
    private static Component said(ServerPlayer player, String raw, Component plain) {
        // 署名のないチャットとして、ほかのmodに流してよいか聞く
        boolean allowed = net.fabricmc.fabric.api.message.v1.ServerMessageEvents.ALLOW_CHAT_MESSAGE.invoker().allowChatMessage(
                net.minecraft.network.chat.PlayerChatMessage.unsigned(player.getUUID(), raw), player,
                net.minecraft.network.chat.ChatType.bind(net.minecraft.network.chat.ChatType.CHAT, player));
        return allowed ? plain : null;
    }
//#elif FABRIC and MC>=11900
    private static Component said(ServerPlayer player, String raw, Component plain) {
        boolean allowed = net.fabricmc.fabric.api.message.v1.ServerMessageEvents.ALLOW_CHAT_MESSAGE.invoker().allowChatMessage(
                net.minecraft.network.chat.PlayerChatMessage.system(new net.minecraft.network.chat.ChatMessageContent(raw)), player,
                net.minecraft.network.chat.ChatType.bind(net.minecraft.network.chat.ChatType.CHAT, player));
        return allowed ? plain : null;
    }
//#elif FABRIC
    private static Component said(ServerPlayer player, String raw, Component plain) {
        return plain; // 1.19 より前の Fabric には、チャットのイベントがない
    }
//#endif
}
