package com.eeeeeeruki.minecrafttweak.network;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;
import com.eeeeeeruki.minecrafttweak.server.ChatImageServer;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlerEvent;
import net.neoforged.neoforge.network.registration.IPayloadRegistrar;

/**
 * チャットの画像の通信（NeoForge 1.20.4 の書き方）。サーバーにこのmodがなくても入れるように、なくてもいい通信にしている。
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
    public record Upload(int index, int total, String caption, byte[] data) implements CustomPacketPayload {
        public Upload(FriendlyByteBuf buf) {
            this(buf.readVarInt(), buf.readVarInt(), buf.readUtf(256), buf.readByteArray(UPLOAD_CHUNK));
        }

        @Override
        public void write(FriendlyByteBuf buf) {
            buf.writeVarInt(index);
            buf.writeVarInt(total);
            buf.writeUtf(caption, 256);
            buf.writeByteArray(data);
        }

        @Override
        public ResourceLocation id() {
            return UPLOAD;
        }
    }

    /** 「この画像をください」（プレイヤー → サーバー）。 */
    public record Request(String imageId) implements CustomPacketPayload {
        public Request(FriendlyByteBuf buf) {
            this(buf.readUtf(40));
        }

        @Override
        public void write(FriendlyByteBuf buf) {
            buf.writeUtf(imageId, 40);
        }

        @Override
        public ResourceLocation id() {
            return REQUEST;
        }
    }

    /** 画像の一部（サーバー → プレイヤー）。total が 0 なら「その画像はもうない」。 */
    public record Data(String imageId, int index, int total, byte[] data) implements CustomPacketPayload {
        public Data(FriendlyByteBuf buf) {
            this(buf.readUtf(40), buf.readVarInt(), buf.readVarInt(), buf.readByteArray(DATA_CHUNK));
        }

        @Override
        public void write(FriendlyByteBuf buf) {
            buf.writeUtf(imageId, 40);
            buf.writeVarInt(index);
            buf.writeVarInt(total);
            buf.writeByteArray(data);
        }

        @Override
        public ResourceLocation id() {
            return DATA;
        }
    }

    public static void register(IEventBus modBus) {
        if (registered) {
            return;
        }
        registered = true;
        modBus.addListener((RegisterPayloadHandlerEvent e) -> {
            IPayloadRegistrar r = e.registrar(MinecraftTweak.MODID).versioned("1").optional();
            r.play(UPLOAD, Upload::new, handler -> handler.server((p, ctx) -> ctx.workHandler().submitAsync(() -> {
                if (ctx.player().orElse(null) instanceof ServerPlayer player) {
                    ChatImageServer.onUpload(player, p.index(), p.total(), p.caption(), p.data());
                }
            })));
            r.play(REQUEST, Request::new, handler -> handler.server((p, ctx) -> ctx.workHandler().submitAsync(() -> {
                if (ctx.player().orElse(null) instanceof ServerPlayer player) {
                    ChatImageServer.onRequest(player, p.imageId());
                }
            })));
            r.play(DATA, Data::new, handler -> handler.client((p, ctx) -> ctx.workHandler().submitAsync(() -> ClientHook.onData(p))));
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> ChatImageServer.onLogout(e.getEntity().getUUID()));
    }

    private static final class ClientHook {
        static void onData(Data p) {
            com.eeeeeeruki.minecrafttweak.client.feature.ChatImages.onServerData(p.imageId(), p.index(), p.total(), p.data());
        }
    }

    public static void sendData(ServerPlayer player, String imageId, int index, int total, byte[] data) {
        PacketDistributor.PLAYER.with(player).send(new Data(imageId, index, total, data));
    }

    public static void sendUpload(int index, int total, String caption, byte[] data) {
        PacketDistributor.SERVER.noArg().send(new Upload(index, total, caption, data));
    }

    public static void sendRequest(String imageId) {
        PacketDistributor.SERVER.noArg().send(new Request(imageId));
    }
}
