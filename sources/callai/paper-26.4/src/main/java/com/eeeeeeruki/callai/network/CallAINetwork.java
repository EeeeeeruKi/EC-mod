package com.eeeeeeruki.callai.network;

import com.eeeeeeruki.callai.ServerPlayer;

/** Paper 版にはクライアントとの通信がありません */
public final class CallAINetwork {
    private CallAINetwork() {}

    public static boolean clientHasMod(ServerPlayer player) {
        return false;
    }
}
