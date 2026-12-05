package com.eeeeeeruki.minecrafttweak.legacy;

import com.eeeeeeruki.minecrafttweak.MinecraftTweak;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.network.NetHandlerPlayServer;
import net.minecraft.network.PacketBuffer;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.network.FMLEventChannel;
import net.minecraftforge.fml.common.network.FMLNetworkEvent;
import net.minecraftforge.fml.common.network.NetworkRegistry;
import net.minecraftforge.fml.common.network.internal.FMLProxyPacket;

import java.util.HashMap;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * 1.12.2 版の通信。1つの通信路 "minecrafttweak" に、最初の1バイトで種類を入れて送る。
 * サーバーにこのmodがあるかは、入ったときにあいさつ（HELLO）を送って、返事が来たかで分かる。
 */
public final class Net {
    public static final String CHANNEL_NAME = "minecrafttweak";
    public static final int HELLO = 0;
    public static final int LONG_CHAT = 1;
    public static final int IMAGE_UPLOAD = 2;
    public static final int IMAGE_REQUEST = 3;
    public static final int IMAGE_DATA = 4;

    private static FMLEventChannel channel;
    private static final Map<Integer, BiConsumer<EntityPlayerMP, PacketBuffer>> SERVER = new HashMap<>();
    private static final Map<Integer, Consumer<PacketBuffer>> CLIENT = new HashMap<>();
    /** サーバーにこのmodがあるか（クライアント側）。 */
    public static volatile boolean serverHasMod;

    private Net() {
    }

    public static void init() {
        if (channel != null) {
            return;
        }
        channel = NetworkRegistry.INSTANCE.newEventDrivenChannel(CHANNEL_NAME);
        channel.register(new Handler());
        onServer(HELLO, (player, buf) -> sendTo(player, HELLO, out -> {
        }));
        onClient(HELLO, buf -> serverHasMod = true);
    }

    public static void onServer(int id, BiConsumer<EntityPlayerMP, PacketBuffer> handler) {
        SERVER.put(id, handler);
    }

    public static void onClient(int id, Consumer<PacketBuffer> handler) {
        CLIENT.put(id, handler);
    }

    private static FMLProxyPacket packet(int id, Consumer<PacketBuffer> writer) {
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        buf.writeByte(id);
        writer.accept(buf);
        return new FMLProxyPacket(buf, CHANNEL_NAME);
    }

    public static void sendToServer(int id, Consumer<PacketBuffer> writer) {
        if (channel != null) {
            channel.sendToServer(packet(id, writer));
        }
    }

    public static void sendTo(EntityPlayerMP player, int id, Consumer<PacketBuffer> writer) {
        if (channel != null) {
            channel.sendTo(packet(id, writer), player);
        }
    }

    public static final class Handler {
        @SubscribeEvent
        public void onServerPacket(FMLNetworkEvent.ServerCustomPacketEvent event) {
            ByteBuf raw = event.getPacket().payload();
            PacketBuffer buf = new PacketBuffer(raw.copy());
            EntityPlayerMP player = ((NetHandlerPlayServer) event.getHandler()).player;
            int id = buf.readByte();
            BiConsumer<EntityPlayerMP, PacketBuffer> handler = SERVER.get(id);
            if (handler == null || player == null) {
                return;
            }
            MinecraftServer server = FMLCommonHandler.instance().getMinecraftServerInstance();
            if (server == null) {
                return;
            }
            // 通信のスレッドから、サーバーのメインスレッドに移して動かす
            server.addScheduledTask(() -> {
                try {
                    handler.accept(player, buf);
                } catch (Throwable t) {
                    MinecraftTweak.LOGGER.warn("minEcraft twEEk: bad packet {} from {}", id, player.getName(), t);
                }
            });
        }

        @SubscribeEvent
        public void onClientPacket(FMLNetworkEvent.ClientCustomPacketEvent event) {
            PacketBuffer buf = new PacketBuffer(event.getPacket().payload().copy());
            int id = buf.readByte();
            Consumer<PacketBuffer> handler = CLIENT.get(id);
            if (handler == null) {
                return;
            }
            ClientHooks.schedule(() -> {
                try {
                    handler.accept(buf);
                } catch (Throwable t) {
                    MinecraftTweak.LOGGER.warn("minEcraft twEEk: bad packet {} from the server", id, t);
                }
            });
        }
    }

    /** クライアントだけのクラスを、サーバーで読みこまないように分けておく。 */
    private static final class ClientHooks {
        static void schedule(Runnable task) {
            net.minecraft.client.Minecraft.getMinecraft().addScheduledTask(task);
        }
    }
}
