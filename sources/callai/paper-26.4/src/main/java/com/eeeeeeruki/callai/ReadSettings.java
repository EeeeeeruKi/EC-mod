package com.eeeeeeruki.callai;

/** 画面の読み取りはクライアントの MOD が要るので、Paper 版では使えません */
public final class ReadSettings {
    private ReadSettings() {}

    public static boolean isEnabled(ServerPlayer player) {
        return false;
    }

    public static void set(ServerPlayer player, boolean on) {}

    public static void unload() {}
}
