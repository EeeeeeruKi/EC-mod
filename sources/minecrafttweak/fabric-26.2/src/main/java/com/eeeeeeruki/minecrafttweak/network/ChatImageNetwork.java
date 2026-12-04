package com.eeeeeeruki.minecrafttweak.network;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;
import com.eeeeeeruki.minecrafttweak.server.ChatImageServer;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import com.eeeeeeruki.minecrafttweak.platform.IEventBus;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

/**
 * チャットの画像の通信。サーバーにこのmodがなくても入れるように、なくてもいい通信（optional）にしている。
 * サーバーへの1回の通信は 32KB までなので、画像は 30000 バイトずつに分けて送る。
 */
public final class ChatImageNetwork {
    public static final int UPLOAD_CHUNK = 30000;
    public static final int DATA_CHUNK = 512 * 1024;
    private static boolean registered;

    private ChatImageNetwork() {
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MinecraftTweak.MODID, path);
    }

    /** 画像ファイルの一部（プレイヤー → サーバー）。 */
    public record Upload(int index, int total, String caption, byte[] data) implements CustomPacketPayload {
        public static final Type<Upload> TYPE = new Type<>(id("chat_image_upload"));
        public static final StreamCodec<FriendlyByteBuf, Upload> CODEC = StreamCodec.of(
                (buf, p) -> {
                    buf.writeVarInt(p.index);
                    buf.writeVarInt(p.total);
                    buf.writeUtf(p.caption, 256);
                    buf.writeByteArray(p.data);
                },
                buf -> new Upload(buf.readVarInt(), buf.readVarInt(), buf.readUtf(256), buf.readByteArray(UPLOAD_CHUNK)));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** 「この画像をください」（プレイヤー → サーバー）。 */
    public record Request(String imageId) implements CustomPacketPayload {
        public static final Type<Request> TYPE = new Type<>(id("chat_image_request"));
        public static final StreamCodec<FriendlyByteBuf, Request> CODEC = StreamCodec.of(
                (buf, p) -> buf.writeUtf(p.imageId, 40),
                buf -> new Request(buf.readUtf(40)));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** 画像の一部（サーバー → プレイヤー）。total が 0 なら「その画像はもうない」。 */
    public record Data(String imageId, int index, int total, byte[] data) implements CustomPacketPayload {
        public static final Type<Data> TYPE = new Type<>(id("chat_image_data"));
        public static final StreamCodec<FriendlyByteBuf, Data> CODEC = StreamCodec.of(
                (buf, p) -> {
                    buf.writeUtf(p.imageId, 40);
                    buf.writeVarInt(p.index);
                    buf.writeVarInt(p.total);
                    buf.writeByteArray(p.data);
                },
                buf -> new Data(buf.readUtf(40), buf.readVarInt(), buf.readVarInt(), buf.readByteArray(DATA_CHUNK)));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public static void register(IEventBus modBus) {
        if (registered) {
            return;
        }
        registered = true;
        PayloadTypeRegistry.serverboundPlay().register(Upload.TYPE, Upload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(Request.TYPE, Request.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Data.TYPE, Data.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Upload.TYPE, (p, ctx) -> {
            ServerPlayer player = ctx.player();
            player.level().getServer().execute(() -> ChatImageServer.onUpload(player, p.index(), p.total(), p.caption(), p.data()));
        });
        ServerPlayNetworking.registerGlobalReceiver(Request.TYPE, (p, ctx) -> {
            ServerPlayer player = ctx.player();
            player.level().getServer().execute(() -> ChatImageServer.onRequest(player, p.imageId()));
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> ChatImageServer.onLogout(handler.getPlayer().getUUID()));
    }

    /** クライアントで、サーバーから届く画像を受け取れるようにする（ChatImages.register から呼ぶ）。 */
    public static void registerClient() {
        ClientHook.register();
    }

    private static final class ClientHook {
        static void register() {
            net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(Data.TYPE,
                    (p, ctx) -> ctx.client().execute(() -> com.eeeeeeruki.minecrafttweak.client.feature.ChatImages
                            .onServerData(p.imageId(), p.index(), p.total(), p.data())));
        }

        static void send(net.minecraft.network.protocol.common.custom.CustomPacketPayload p) {
            net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(p);
        }
    }

    public static void sendData(ServerPlayer player, String imageId, int index, int total, byte[] data) {
        ServerPlayNetworking.send(player, new Data(imageId, index, total, data));
    }

    public static void sendUpload(int index, int total, String caption, byte[] data) {
        ClientHook.send(new Upload(index, total, caption, data));
    }

    public static void sendRequest(String imageId) {
        ClientHook.send(new Request(imageId));
    }
}
