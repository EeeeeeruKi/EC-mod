package com.eeeeeeruki.minecrafttweak.network;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;
import com.eeeeeeruki.minecrafttweak.platform.IEventBus;
import com.eeeeeeruki.minecrafttweak.server.LongChatServer;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/** 長いチャット・コマンドを送る通信（サーバーにこのmodがなくても入れるよう、なくてもいい通信）。 */
public final class LongChatNetwork {
    public static final int MAX = 8000;
    public static final ResourceLocation ID = new ResourceLocation(MinecraftTweak.MODID, "long_chat");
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

    public static void register(IEventBus modBus) {
        if (registered) {
            return;
        }
        registered = true;
        ServerPlayNetworking.registerGlobalReceiver(ID, (server, player, handler, buf, sender) -> {
            Message p = Message.decode(buf);
            server.execute(() -> LongChatServer.onMessage(player, p.command(), p.text()));
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> LongChatServer.onLogout(handler.getPlayer().getUUID()));
    }

    public static void send(boolean command, String text) {
        FriendlyByteBuf buf = PacketByteBufs.create();
        new Message(command, text).encode(buf);
        ClientHook.send(buf);
    }

    private static final class ClientHook {
        static void send(FriendlyByteBuf buf) {
            net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(ID, buf);
        }
    }
}
