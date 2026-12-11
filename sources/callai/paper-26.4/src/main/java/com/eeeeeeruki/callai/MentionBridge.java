package com.eeeeeeruki.callai;

/** Paper 版には Mention Mod が無いので何もしません */
final class MentionBridge {
    static final int IDLE = 0;
    static final int THINKING = 1;
    static final int REPLYING = 2;

    private MentionBridge() {}

    static boolean available() {
        return false;
    }

    static void setStatus(ServerPlayer player, String bot, int status) {}
}
