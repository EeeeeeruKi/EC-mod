package com.eeeeeeruki.minecrafttweak.network;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;
import com.eeeeeeruki.minecrafttweak.platform.IEventBus;
import com.eeeeeeruki.minecrafttweak.server.ChatImageServer;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/**
 * チャットの画像の通信。サーバーにこのmodがなくても入れるように、なくてもいい通信にしている。
 * サーバーへの1回の通信は 32KB までなので、画像は 30000 バイトずつに分けて送る。
 */
public final class ChatImageNetwork {
    public static final int UPLOAD_CHUNK = 30000;
    public static final int DATA_CHUNK = 512 * 1024;
    public static final ResourceLocation UPLOAD = id("chat_image_upload");
    public static final ResourceLocation REQUEST = id("chat_image_request");
    public static final ResourceLocation DATA = id("chat_image_data");
    private static boolean registered;

    private ChatImageNetwork() {
    }

    private static ResourceLocation id(String path) {
        return new ResourceLocation(MinecraftTweak.MODID, path);
    }

    /** 画像ファイルの一部（プレイヤー → サーバー）。 */
    public record Upload(int index, int total, String caption, byte[] data) {
        void encode(FriendlyByteBuf buf) {
            buf.writeVarInt(index);
            buf.writeVarInt(total);
            buf.writeUtf(caption, 256);
            buf.writeByteArray(data);
        }

        static Upload decode(FriendlyByteBuf buf) {
            return new Upload(buf.readVarInt(), buf.readVarInt(), buf.readUtf(256), buf.readByteArray(UPLOAD_CHUNK));
        }
    }

    /** 「この画像をください」（プレイヤー → サーバー）。 */
    public record Request(String imageId) {
        void encode(FriendlyByteBuf buf) {
            buf.writeUtf(imageId, 40);
        }

        static Request decode(FriendlyByteBuf buf) {
            return new Request(buf.readUtf(40));
        }
    }

    /** 画像の一部（サーバー → プレイヤー）。total が 0 なら「その画像はもうない」。 */
    public record Data(String imageId, int index, int total, byte[] data) {
        void encode(FriendlyByteBuf buf) {
            buf.writeUtf(imageId, 40);
            buf.writeVarInt(index);
            buf.writeVarInt(total);
            buf.writeByteArray(data);
        }

        static Data decode(FriendlyByteBuf buf) {
            return new Data(buf.readUtf(40), buf.readVarInt(), buf.readVarInt(), buf.readByteArray(DATA_CHUNK));
        }
    }

    public static void register(IEventBus modBus) {
        if (registered) {
            return;
        }
        registered = true;
        ServerPlayNetworking.registerGlobalReceiver(UPLOAD, (server, player, handler, buf, sender) -> {
            Upload p = Upload.decode(buf);
            server.execute(() -> ChatImageServer.onUpload(player, p.index(), p.total(), p.caption(), p.data()));
        });
        ServerPlayNetworking.registerGlobalReceiver(REQUEST, (server, player, handler, buf, sender) -> {
            Request p = Request.decode(buf);
            server.execute(() -> ChatImageServer.onRequest(player, p.imageId()));
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> ChatImageServer.onLogout(handler.getPlayer().getUUID()));
    }

    /** クライアントで、サーバーから届く画像を受け取れるようにする（ChatImages.register から呼ぶ）。 */
    public static void registerClient() {
        ClientHook.register();
    }

    private static final class ClientHook {
        static void register() {
            net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(DATA, (client, handler, buf, sender) -> {
                Data p = Data.decode(buf);
                client.execute(() -> com.eeeeeeruki.minecrafttweak.client.feature.ChatImages
                        .onServerData(p.imageId(), p.index(), p.total(), p.data()));
            });
        }

        static void send(ResourceLocation id, FriendlyByteBuf buf) {
            net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(id, buf);
        }
    }

    public static void sendData(ServerPlayer player, String imageId, int index, int total, byte[] data) {
        FriendlyByteBuf buf = PacketByteBufs.create();
        new Data(imageId, index, total, data).encode(buf);
        ServerPlayNetworking.send(player, DATA, buf);
    }

    public static void sendUpload(int index, int total, String caption, byte[] data) {
        FriendlyByteBuf buf = PacketByteBufs.create();
        new Upload(index, total, caption, data).encode(buf);
        ClientHook.send(UPLOAD, buf);
    }

    public static void sendRequest(String imageId) {
        FriendlyByteBuf buf = PacketByteBufs.create();
        new Request(imageId).encode(buf);
        ClientHook.send(REQUEST, buf);
    }
}
