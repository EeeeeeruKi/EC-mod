//#if NEOFORGE and MC>=12005
package com.eeeeeeruki.minecrafttweak.network;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;
import com.eeeeeeruki.minecrafttweak.server.ChatImageServer;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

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

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MinecraftTweak.MODID, path);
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
        modBus.addListener(ChatImageNetwork::onRegister);
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> ChatImageServer.onLogout(e.getEntity().getUUID()));
    }

    private static void onRegister(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1").optional();
        registrar.playToServer(Upload.TYPE, Upload.CODEC, (p, ctx) -> {
            if (ctx.player() instanceof ServerPlayer player) {
                ChatImageServer.onUpload(player, p.index(), p.total(), p.caption(), p.data());
            }
        });
        registrar.playToServer(Request.TYPE, Request.CODEC, (p, ctx) -> {
            if (ctx.player() instanceof ServerPlayer player) {
                ChatImageServer.onRequest(player, p.imageId());
            }
        });
        registrar.playToClient(Data.TYPE, Data.CODEC, (p, ctx) -> ClientHook.onData(p));
    }

    private static final class ClientHook {
        static void onData(Data p) {
            com.eeeeeeruki.minecrafttweak.client.feature.ChatImages.onServerData(p.imageId(), p.index(), p.total(), p.data());
        }
    }

    public static void sendData(ServerPlayer player, String imageId, int index, int total, byte[] data) {
        PacketDistributor.sendToPlayer(player, new Data(imageId, index, total, data));
    }

    public static void sendUpload(int index, int total, String caption, byte[] data) {
        PacketDistributor.sendToServer(new Upload(index, total, caption, data));
    }

    public static void sendRequest(String imageId) {
        PacketDistributor.sendToServer(new Request(imageId));
    }
}
//#elif NEOFORGE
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
        return ResourceLocation.fromNamespaceAndPath(MinecraftTweak.MODID, path);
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
//#elif FORGE and MC>=12002
package com.eeeeeeruki.minecrafttweak.network;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;
import com.eeeeeeruki.minecrafttweak.server.ChatImageServer;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.network.ChannelBuilder;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.SimpleChannel;

/**
 * チャットの画像の通信。サーバーにこのmodがなくても入れるように、なくてもいい通信（optional）にしている。
 * サーバーへの1回の通信は 32KB までなので、画像は 30000 バイトずつに分けて送る。
 */
public final class ChatImageNetwork {
    public static final int UPLOAD_CHUNK = 30000;
    public static final int DATA_CHUNK = 512 * 1024;
    public static final SimpleChannel CHANNEL = ChannelBuilder
            .named(ResourceLocation.fromNamespaceAndPath(MinecraftTweak.MODID, "chat_image"))
            .networkProtocolVersion(1)
            .optional()
            .simpleChannel();
    private static boolean registered;

    private ChatImageNetwork() {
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
        CHANNEL.messageBuilder(Upload.class, 0, NetworkDirection.PLAY_TO_SERVER)
                .encoder(Upload::encode).decoder(Upload::decode)
                .consumerMainThread((p, ctx) -> {
                    ServerPlayer player = ctx.getSender();
                    if (player != null) {
                        ChatImageServer.onUpload(player, p.index(), p.total(), p.caption(), p.data());
                    }
                }).add();
        CHANNEL.messageBuilder(Request.class, 1, NetworkDirection.PLAY_TO_SERVER)
                .encoder(Request::encode).decoder(Request::decode)
                .consumerMainThread((p, ctx) -> {
                    ServerPlayer player = ctx.getSender();
                    if (player != null) {
                        ChatImageServer.onRequest(player, p.imageId());
                    }
                }).add();
        CHANNEL.messageBuilder(Data.class, 2, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(Data::encode).decoder(Data::decode)
                .consumerMainThread((p, ctx) -> {
                    if (FMLEnvironment.dist == Dist.CLIENT) {
                        ClientHook.onData(p);
                    }
                }).add();
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> ChatImageServer.onLogout(e.getEntity().getUUID()));
    }

    private static final class ClientHook {
        static void onData(Data p) {
            com.eeeeeeruki.minecrafttweak.client.feature.ChatImages.onServerData(p.imageId(), p.index(), p.total(), p.data());
        }
    }

    public static void sendData(ServerPlayer player, String imageId, int index, int total, byte[] data) {
        CHANNEL.send(new Data(imageId, index, total, data), PacketDistributor.PLAYER.with(player));
    }

    public static void sendUpload(int index, int total, String caption, byte[] data) {
        CHANNEL.send(new Upload(index, total, caption, data), PacketDistributor.SERVER.noArg());
    }

    public static void sendRequest(String imageId) {
        CHANNEL.send(new Request(imageId), PacketDistributor.SERVER.noArg());
    }
}
//#elif FABRIC and MC>=12005
package com.eeeeeeruki.minecrafttweak.network;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;
import com.eeeeeeruki.minecrafttweak.server.ChatImageServer;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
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

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MinecraftTweak.MODID, path);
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
        PayloadTypeRegistry.playC2S().register(Upload.TYPE, Upload.CODEC);
        PayloadTypeRegistry.playC2S().register(Request.TYPE, Request.CODEC);
        PayloadTypeRegistry.playS2C().register(Data.TYPE, Data.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Upload.TYPE, (p, ctx) -> {
            ServerPlayer player = ctx.player();
            player.server.execute(() -> ChatImageServer.onUpload(player, p.index(), p.total(), p.caption(), p.data()));
        });
        ServerPlayNetworking.registerGlobalReceiver(Request.TYPE, (p, ctx) -> {
            ServerPlayer player = ctx.player();
            player.server.execute(() -> ChatImageServer.onRequest(player, p.imageId()));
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
//#elif FORGE and MC<12002
package com.eeeeeeruki.minecrafttweak.network;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;
import com.eeeeeeruki.minecrafttweak.server.ChatImageServer;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.function.Supplier;

/**
 * チャットの画像の通信。サーバーにこのmodがなくても入れるように、どの版でも（なくても）受け入れる。
 * サーバーへの1回の通信は 32KB までなので、画像は 30000 バイトずつに分けて送る。
 */
public final class ChatImageNetwork {
    public static final int UPLOAD_CHUNK = 30000;
    public static final int DATA_CHUNK = 512 * 1024;
    private static final String VERSION = "1";
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(MinecraftTweak.MODID, "chat_image"), () -> VERSION, v -> true, v -> true);
    private static boolean registered;

    private ChatImageNetwork() {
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
        CHANNEL.messageBuilder(Upload.class, 0, NetworkDirection.PLAY_TO_SERVER)
                .encoder(Upload::encode).decoder(Upload::decode)
                .consumerMainThread((Upload p, Supplier<NetworkEvent.Context> ctx) -> {
                    ServerPlayer player = ctx.get().getSender();
                    if (player != null) {
                        ChatImageServer.onUpload(player, p.index(), p.total(), p.caption(), p.data());
                    }
                }).add();
        CHANNEL.messageBuilder(Request.class, 1, NetworkDirection.PLAY_TO_SERVER)
                .encoder(Request::encode).decoder(Request::decode)
                .consumerMainThread((Request p, Supplier<NetworkEvent.Context> ctx) -> {
                    ServerPlayer player = ctx.get().getSender();
                    if (player != null) {
                        ChatImageServer.onRequest(player, p.imageId());
                    }
                }).add();
        CHANNEL.messageBuilder(Data.class, 2, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(Data::encode).decoder(Data::decode)
                .consumerMainThread((Data p, Supplier<NetworkEvent.Context> ctx) ->
                        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientHook.onData(p)))
                .add();
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> ChatImageServer.onLogout(e.getEntity().getUUID()));
    }

    private static final class ClientHook {
        static void onData(Data p) {
            com.eeeeeeruki.minecrafttweak.client.feature.ChatImages.onServerData(p.imageId(), p.index(), p.total(), p.data());
        }
    }

    public static void sendData(ServerPlayer player, String imageId, int index, int total, byte[] data) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new Data(imageId, index, total, data));
    }

    public static void sendUpload(int index, int total, String caption, byte[] data) {
        CHANNEL.sendToServer(new Upload(index, total, caption, data));
    }

    public static void sendRequest(String imageId) {
        CHANNEL.sendToServer(new Request(imageId));
    }
}
//#else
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
//#endif
