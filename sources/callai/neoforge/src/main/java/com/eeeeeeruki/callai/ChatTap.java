package com.eeeeeeruki.callai;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * AIがコマンドを実行したあと、少しのあいだプレイヤーに届いたシステムメッセージを集めます。
 * （Chunky のように、あとからメッセージを送るコマンドの結果もAIに見せるため）
 */
public final class ChatTap {
    private static final Map<UUID, List<String>> TAPS = new ConcurrentHashMap<>();
    private static volatile boolean muted;

    private ChatTap() {}

    public static void start(UUID uuid) {
        TAPS.put(uuid, Collections.synchronizedList(new ArrayList<>()));
    }

    public static List<String> stop(UUID uuid) {
        List<String> l = TAPS.remove(uuid);
        if (l == null) return List.of();
        synchronized (l) {
            return new ArrayList<>(l);
        }
    }

    /** Call AI が自分で転送するメッセージは集めない */
    public static void mute(boolean m) {
        muted = m;
    }

    public static void record(ServerPlayer player, Component message) {
        if (muted || TAPS.isEmpty()) return;
        List<String> l = TAPS.get(player.getUUID());
        if (l == null) return;
        String s = message.getString().trim();
        if (s.isEmpty() || s.startsWith("⚙ ") || s.startsWith("🔍 ") || s.startsWith("📝 ")) return;
        if (s.length() > 300) s = s.substring(0, 300) + "…";
        if (l.size() < 20) l.add(s);
    }
}
