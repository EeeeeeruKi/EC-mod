//#file-if MENTION
//#if NEOFORGE
package com.eeeeeeruki.minecrafttweak.mention.network;

import com.eeeeeeruki.minecrafttweak.mention.ReplyTracker;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.UUID;

public final class MentionNetwork {
    private MentionNetwork() {}

    public static void register(RegisterPayloadHandlersEvent event) {
        // optional: このmodが入っていないクライアントでもサーバーに入れる
        PayloadRegistrar registrar = event.registrar("5").optional();
        registrar.playToClient(MentionPayload.TYPE, MentionPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> ClientBridge.handle(payload)));
        registrar.playToClient(ReplyStatusPayload.TYPE, ReplyStatusPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> ClientBridge.handleStatus(payload)));
        registrar.playToClient(AiStatusPayload.TYPE, AiStatusPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> ClientBridge.handleAi(payload)));
        registrar.playToClient(FeaturesPayload.TYPE, FeaturesPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> ClientBridge.handleFeatures(payload)));
        registrar.playToServer(ReplyPayload.TYPE, ReplyPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> {
                    if (context.player() instanceof ServerPlayer sp) {
                        ReplyTracker.put(sp, payload.target(), payload.snippet(), payload.text());
                    }
                }));
        registrar.playToServer(ReplyStatePayload.TYPE, ReplyStatePayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> {
                    if (context.player() instanceof ServerPlayer sp) {
                        broadcastReplyStatus(sp.getServer(), sp.getUUID(), payload.replying());
                    }
                }));
    }

    public static void sendMention(ServerPlayer target, String sender, String message, int kind) {
        try {
            if (!target.connection.hasChannel(MentionPayload.TYPE)) return;
            PacketDistributor.sendToPlayer(target, new MentionPayload(sender, message, kind));
        } catch (Exception ignored) {
            // クライアントにmodが無いなどで送れなくても、チャット自体は止めない
        }
    }

    public static void sendAiStatus(ServerPlayer target, String name, int state) {
        try {
            if (!target.connection.hasChannel(AiStatusPayload.TYPE)) return;
            PacketDistributor.sendToPlayer(target, new AiStatusPayload(name, state));
        } catch (Exception ignored) {
        }
    }

    /** ログインした人に、このサーバーで使える機能を伝える */
    public static void sendFeatures(ServerPlayer target, boolean ai) {
        try {
            if (!target.connection.hasChannel(FeaturesPayload.TYPE)) return;
            PacketDistributor.sendToPlayer(target, new FeaturesPayload(ai));
        } catch (Exception ignored) {
        }
    }

    /** AIの状態を全員に伝える（チャットの @gemini 用） */
    public static void broadcastAiStatus(MinecraftServer server, String name, int state) {
        if (server == null) return;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) sendAiStatus(p, name, state);
    }

    /** 返信モードかどうかを全員に伝える（Watut の「返信中」表示に使う） */
    public static void broadcastReplyStatus(MinecraftServer server, UUID player, boolean replying) {
        if (server == null) return;
        ReplyStatusPayload payload = new ReplyStatusPayload(player, replying);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            try {
                if (p.connection.hasChannel(ReplyStatusPayload.TYPE)) {
                    PacketDistributor.sendToPlayer(p, payload);
                }
            } catch (Exception ignored) {
            }
        }
    }
}
//#else
package com.eeeeeeruki.minecrafttweak.mention.network;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.UUID;

public final class MentionNetwork {
    private static final String PROTOCOL = "5";

    // acceptMissingOr: このmodが入っていないクライアント・サーバーとも接続できる
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(com.eeeeeeruki.minecrafttweak.MinecraftTweak.MODID, "mention"),
            () -> PROTOCOL,
            NetworkRegistry.acceptMissingOr(PROTOCOL),
            NetworkRegistry.acceptMissingOr(PROTOCOL));

    private MentionNetwork() {}

    public static void register() {
        CHANNEL.messageBuilder(MentionPacket.class, 0, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(MentionPacket::encode)
                .decoder(MentionPacket::decode)
                .consumerMainThread(MentionPacket::handle)
                .add();
        CHANNEL.messageBuilder(ReplyPacket.class, 1, NetworkDirection.PLAY_TO_SERVER)
                .encoder(ReplyPacket::encode)
                .decoder(ReplyPacket::decode)
                .consumerMainThread(ReplyPacket::handle)
                .add();
        CHANNEL.messageBuilder(ReplyStatePacket.class, 2, NetworkDirection.PLAY_TO_SERVER)
                .encoder(ReplyStatePacket::encode)
                .decoder(ReplyStatePacket::decode)
                .consumerMainThread(ReplyStatePacket::handle)
                .add();
        CHANNEL.messageBuilder(ReplyStatusPacket.class, 3, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ReplyStatusPacket::encode)
                .decoder(ReplyStatusPacket::decode)
                .consumerMainThread(ReplyStatusPacket::handle)
                .add();
        CHANNEL.messageBuilder(AiStatusPacket.class, 4, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(AiStatusPacket::encode)
                .decoder(AiStatusPacket::decode)
                .consumerMainThread(AiStatusPacket::handle)
                .add();
        CHANNEL.messageBuilder(FeaturesPacket.class, 5, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(FeaturesPacket::encode)
                .decoder(FeaturesPacket::decode)
                .consumerMainThread(FeaturesPacket::handle)
                .add();
    }

    public static void sendAiStatus(ServerPlayer target, String name, int state) {
        try {
            if (!CHANNEL.isRemotePresent(target.connection.connection)) return;
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> target), new AiStatusPacket(name, state));
        } catch (Exception ignored) {
        }
    }

    public static void sendMention(ServerPlayer target, String sender, String message, int kind) {
        try {
            if (!CHANNEL.isRemotePresent(target.connection.connection)) return;
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> target), new MentionPacket(sender, message, kind));
        } catch (Exception ignored) {
            // クライアントにmodが無いなどで送れなくても、チャット自体は止めない
        }
    }

    /** ログインした人に、このサーバーで使える機能を伝える */
    public static void sendFeatures(ServerPlayer target, boolean ai) {
        try {
            if (!CHANNEL.isRemotePresent(target.connection.connection)) return;
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> target), new FeaturesPacket(ai));
        } catch (Exception ignored) {
        }
    }

    /** AIの状態を全員に伝える（チャットの @gemini 用） */
    public static void broadcastAiStatus(MinecraftServer server, String name, int state) {
        if (server == null) return;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) sendAiStatus(p, name, state);
    }

    /** 返信モードかどうかを全員に伝える（Watut の「返信中」表示に使う） */
    public static void broadcastReplyStatus(MinecraftServer server, UUID player, boolean replying) {
        if (server == null) return;
        ReplyStatusPacket packet = new ReplyStatusPacket(player, replying);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            try {
                if (CHANNEL.isRemotePresent(p.connection.connection)) {
                    CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), packet);
                }
            } catch (Exception ignored) {
            }
        }
    }
}
//#endif
