package com.eeeeeeruki.minecrafttweak.network;

import com.eeeeeeruki.minecrafttweak.legacy.Net;
import com.eeeeeeruki.minecrafttweak.platform.IEventBus;
import com.eeeeeeruki.minecrafttweak.server.LongChatServer;

/** 長いチャット・コマンドを送る通信（1.12.2 版。サーバーにこのmodがなくても入れる）。 */
public final class LongChatNetwork {
    public static final int MAX = 8000;
    private static boolean registered;

    private LongChatNetwork() {
    }

    public static void register(IEventBus modBus) {
        if (registered) {
            return;
        }
        registered = true;
        Net.onServer(Net.LONG_CHAT, (player, buf) -> {
            boolean command = buf.readBoolean();
            String text = buf.readString(MAX);
            LongChatServer.onMessage(player, command, text);
        });
    }

    public static void send(boolean command, String text) {
        Net.sendToServer(Net.LONG_CHAT, buf -> {
            buf.writeBoolean(command);
            buf.writeString(text);
        });
    }
}
