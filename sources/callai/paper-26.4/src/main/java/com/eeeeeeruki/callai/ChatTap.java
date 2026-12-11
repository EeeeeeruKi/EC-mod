package com.eeeeeeruki.callai;

import java.util.List;
import java.util.UUID;

/**
 * Paper 版では、プレイヤーに届くメッセージを横から読めないので何もしません。
 * （コマンドのあとから届くメッセージは、コマンドを実行した送り主の側で受け取ります）
 */
public final class ChatTap {
    private ChatTap() {}

    public static void start(UUID uuid) {}

    public static List<String> stop(UUID uuid) {
        return List.of();
    }

    public static void mute(boolean on) {}
}
