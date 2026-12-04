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
    public static final ResourceLocation ID = new ResourceLocation(MinecraftTweak.MODID, "long_chat");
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
