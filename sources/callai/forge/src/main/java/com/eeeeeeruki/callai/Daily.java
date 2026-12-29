package com.eeeeeeruki.callai;

import net.minecraft.server.level.ServerPlayer;

import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** 1人が1日にAIに話しかけられる回数の上限（自分のキーを使う人は数えません。サーバーを再起動すると0に戻ります） */
final class Daily {
    private record Count(long day, int used) {}

    private static final Map<UUID, Count> COUNTS = new ConcurrentHashMap<>();

    private Daily() {}

    /** 1回使います。もう使い切っていたら false */
    static boolean use(ServerPlayer player) {
        int limit = GeminiConfig.DAILY_LIMIT.get();
        if (limit <= 0) return true;
        String kind = KeyStore.currentKind();
        String own = KeyStore.ownKey(player, kind);
        if (!own.isEmpty() && own.equals(KeyStore.keyFor(player, kind))) return true;
        return use(player.getUUID(), LocalDate.now().toEpochDay(), limit);
    }

    static boolean use(UUID uuid, long today, int limit) {
        Count c = COUNTS.get(uuid);
        int used = c == null || c.day() != today ? 0 : c.used();
        if (used >= limit) return false;
        COUNTS.put(uuid, new Count(today, used + 1));
        return true;
    }
}
