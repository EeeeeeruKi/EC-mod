package com.eeeeeeruki.minecrafttweak.network;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;
import com.eeeeeeruki.minecrafttweak.server.LongChatServer;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.bus.BusGroup;
import net.minecraftforge.network.ChannelBuilder;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.SimpleChannel;

/** 長いチャット・コマンドを送る通信（サーバーにこのmodがなくても入れるよう、なくてもいい通信）。 */
public final class LongChatNetwork {
    public static final int MAX = 8000;
    public static final SimpleChannel CHANNEL = ChannelBuilder
            .named(ResourceLocation.fromNamespaceAndPath(MinecraftTweak.MODID, "long_chat"))
            .networkProtocolVersion(1)
            .optional()
            .simpleChannel();
    private static boolean registered;

    private LongChatNetwork() {
    }

    /** 長いチャットかコマンド（プレイヤー → サーバー）。 */
    public record Message(boolean command, String text) {
        void encode(FriendlyByteBuf buf) {
            buf.writeBoolean(command);
            buf.writeUtf(text, MAX);
        }

        static Message decode(FriendlyByteBuf buf) {
            return new Message(buf.readBoolean(), buf.readUtf(MAX));
        }
    }

    public static void register(BusGroup modBus) {
        if (registered) {
            return;
        }
        registered = true;
        CHANNEL.messageBuilder(Message.class, 0, NetworkDirection.PLAY_TO_SERVER)
                .encoder(Message::encode).decoder(Message::decode)
                .consumerMainThread((p, ctx) -> {
                    ServerPlayer player = ctx.getSender();
                    if (player != null) {
                        LongChatServer.onMessage(player, p.command(), p.text());
                    }
                }).add();
        net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent.BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> LongChatServer.onLogout(e.getEntity().getUUID()));
    }

    public static void send(boolean command, String text) {
        CHANNEL.send(new Message(command, text), PacketDistributor.SERVER.noArg());
    }
}
