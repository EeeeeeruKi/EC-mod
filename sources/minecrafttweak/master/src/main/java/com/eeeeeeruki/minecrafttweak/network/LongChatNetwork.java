//#if NEOFORGE and MC>=12005
package com.eeeeeeruki.minecrafttweak.network;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;
import com.eeeeeeruki.minecrafttweak.server.LongChatServer;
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

/** 長いチャット・コマンドを送る通信（サーバーにこのmodがなくても入れるよう、なくてもいい通信）。 */
public final class LongChatNetwork {
    public static final int MAX = 8000;
    private static boolean registered;

    private LongChatNetwork() {
    }

    /** 長いチャットかコマンド（プレイヤー → サーバー）。 */
    public record Message(boolean command, String text) implements CustomPacketPayload {
        public static final Type<Message> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(MinecraftTweak.MODID, "long_chat"));
        public static final StreamCodec<FriendlyByteBuf, Message> CODEC = StreamCodec.of(
                (buf, p) -> {
                    buf.writeBoolean(p.command);
                    buf.writeUtf(p.text, MAX);
                },
                buf -> new Message(buf.readBoolean(), buf.readUtf(MAX)));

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
        modBus.addListener((RegisterPayloadHandlersEvent e) -> e.registrar("1").optional()
                .playToServer(Message.TYPE, Message.CODEC, (p, ctx) -> {
                    if (ctx.player() instanceof ServerPlayer player) {
                        LongChatServer.onMessage(player, p.command(), p.text());
                    }
                }));
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> LongChatServer.onLogout(e.getEntity().getUUID()));
    }

    public static void send(boolean command, String text) {
        PacketDistributor.sendToServer(new Message(command, text));
    }
}
//#elif NEOFORGE
package com.eeeeeeruki.minecrafttweak.network;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;
import com.eeeeeeruki.minecrafttweak.server.LongChatServer;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlerEvent;

/** 長いチャット・コマンドを送る通信（NeoForge 1.20.4 の書き方。なくてもいい通信）。 */
public final class LongChatNetwork {
    public static final int MAX = 8000;
    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(MinecraftTweak.MODID, "long_chat");
    private static boolean registered;

    private LongChatNetwork() {
    }

    /** 長いチャットかコマンド（プレイヤー → サーバー）。 */
    public record Message(boolean command, String text) implements CustomPacketPayload {
        public Message(FriendlyByteBuf buf) {
            this(buf.readBoolean(), buf.readUtf(MAX));
        }

        @Override
        public void write(FriendlyByteBuf buf) {
            buf.writeBoolean(command);
            buf.writeUtf(text, MAX);
        }

        @Override
        public ResourceLocation id() {
            return ID;
        }
    }

    public static void register(IEventBus modBus) {
        if (registered) {
            return;
        }
        registered = true;
        modBus.addListener((RegisterPayloadHandlerEvent e) -> e.registrar(MinecraftTweak.MODID).versioned("1").optional()
                .play(ID, Message::new, handler -> handler.server((p, ctx) -> ctx.workHandler().submitAsync(() -> {
                    if (ctx.player().orElse(null) instanceof ServerPlayer player) {
                        LongChatServer.onMessage(player, p.command(), p.text());
                    }
                }))));
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> LongChatServer.onLogout(e.getEntity().getUUID()));
    }

    public static void send(boolean command, String text) {
        PacketDistributor.SERVER.noArg().send(new Message(command, text));
    }
}
//#elif FORGE and MC>=12002
package com.eeeeeeruki.minecrafttweak.network;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;
import com.eeeeeeruki.minecrafttweak.server.LongChatServer;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.IEventBus;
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

    public static void register(IEventBus modBus) {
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
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> LongChatServer.onLogout(e.getEntity().getUUID()));
    }

    public static void send(boolean command, String text) {
        CHANNEL.send(new Message(command, text), PacketDistributor.SERVER.noArg());
    }
}
//#elif FABRIC and MC>=12005
package com.eeeeeeruki.minecrafttweak.network;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;
import com.eeeeeeruki.minecrafttweak.server.LongChatServer;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import com.eeeeeeruki.minecrafttweak.platform.IEventBus;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

/** 長いチャット・コマンドを送る通信（サーバーにこのmodがなくても入れるよう、なくてもいい通信）。 */
public final class LongChatNetwork {
    public static final int MAX = 8000;
    private static boolean registered;

    private LongChatNetwork() {
    }

    /** 長いチャットかコマンド（プレイヤー → サーバー）。 */
    public record Message(boolean command, String text) implements CustomPacketPayload {
        public static final Type<Message> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(MinecraftTweak.MODID, "long_chat"));
        public static final StreamCodec<FriendlyByteBuf, Message> CODEC = StreamCodec.of(
                (buf, p) -> {
                    buf.writeBoolean(p.command);
                    buf.writeUtf(p.text, MAX);
                },
                buf -> new Message(buf.readBoolean(), buf.readUtf(MAX)));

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
        PayloadTypeRegistry.playC2S().register(Message.TYPE, Message.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Message.TYPE, (p, ctx) -> {
            ServerPlayer player = ctx.player();
            player.server.execute(() -> LongChatServer.onMessage(player, p.command(), p.text()));
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> LongChatServer.onLogout(handler.getPlayer().getUUID()));
    }

    public static void send(boolean command, String text) {
        ClientHook.send(new Message(command, text));
    }

    private static final class ClientHook {
        static void send(Message m) {
            net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(m);
        }
    }
}
//#elif FORGE and MC<12002
package com.eeeeeeruki.minecrafttweak.network;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;
import com.eeeeeeruki.minecrafttweak.server.LongChatServer;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.function.Supplier;

/** 長いチャット・コマンドを送る通信（サーバーにこのmodがなくても入れるよう、どの版でも受け入れる）。 */
public final class LongChatNetwork {
    public static final int MAX = 8000;
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(MinecraftTweak.MODID, "long_chat"), () -> "1", v -> true, v -> true);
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
        CHANNEL.messageBuilder(Message.class, 0, NetworkDirection.PLAY_TO_SERVER)
                .encoder(Message::encode).decoder(Message::decode)
                .consumerMainThread((Message p, Supplier<NetworkEvent.Context> ctx) -> {
                    ServerPlayer player = ctx.get().getSender();
                    if (player != null) {
                        LongChatServer.onMessage(player, p.command(), p.text());
                    }
                }).add();
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> LongChatServer.onLogout(e.getEntity().getUUID()));
    }

    public static void send(boolean command, String text) {
        CHANNEL.sendToServer(new Message(command, text));
    }
}
//#else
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
//#endif
