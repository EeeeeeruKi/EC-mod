package com.eeeeeeruki.minecrafttweak.network;

import com.eeeeeeruki.minecrafttweak.legacy.Net;
import com.eeeeeeruki.minecrafttweak.platform.IEventBus;
import com.eeeeeeruki.minecrafttweak.server.ChatImageServer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraftforge.fml.common.FMLCommonHandler;

/**
 * チャットの画像の通信（1.12.2 版）。サーバーにこのmodがなくても入れる。
 * サーバーへの1回の通信は 32KB までなので、画像は 30000 バイトずつに分けて送る。
 */
public final class ChatImageNetwork {
    public static final int UPLOAD_CHUNK = 30000;
    public static final int DATA_CHUNK = 512 * 1024;
    private static boolean registered;

    private ChatImageNetwork() {
    }

    public static void register(IEventBus modBus) {
        if (registered) {
            return;
        }
        registered = true;
        Net.onServer(Net.IMAGE_UPLOAD, (player, buf) -> {
            int index = buf.readVarInt();
            int total = buf.readVarInt();
            String caption = buf.readString(256);
            byte[] data = buf.readByteArray(UPLOAD_CHUNK);
            ChatImageServer.onUpload(player, index, total, caption, data);
        });
        Net.onServer(Net.IMAGE_REQUEST, (player, buf) -> ChatImageServer.onRequest(player, buf.readString(40)));
        if (FMLCommonHandler.instance().getSide().isClient()) {
            ClientHook.register();
        }
    }

    private static final class ClientHook {
        static void register() {
            Net.onClient(Net.IMAGE_DATA, buf -> {
                String id = buf.readString(40);
                int index = buf.readVarInt();
                int total = buf.readVarInt();
                byte[] data = buf.readByteArray(DATA_CHUNK);
                com.eeeeeeruki.minecrafttweak.client.feature.ChatImages.onServerData(id, index, total, data);
            });
        }
    }

    public static void sendData(EntityPlayerMP player, String imageId, int index, int total, byte[] data) {
        Net.sendTo(player, Net.IMAGE_DATA, buf -> {
            buf.writeString(imageId);
            buf.writeVarInt(index);
            buf.writeVarInt(total);
            buf.writeByteArray(data);
        });
    }

    public static void sendUpload(int index, int total, String caption, byte[] data) {
        Net.sendToServer(Net.IMAGE_UPLOAD, buf -> {
            buf.writeVarInt(index);
            buf.writeVarInt(total);
            buf.writeString(caption);
            buf.writeByteArray(data);
        });
    }

    public static void sendRequest(String imageId) {
        Net.sendToServer(Net.IMAGE_REQUEST, buf -> buf.writeString(imageId));
    }
}
