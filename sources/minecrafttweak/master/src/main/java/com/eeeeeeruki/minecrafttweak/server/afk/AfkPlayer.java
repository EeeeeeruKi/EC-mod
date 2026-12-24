//#file-if AFK
package com.eeeeeeruki.minecrafttweak.server.afk;

/** ServerPlayer に足す印。true のあいだは当たり判定がない（AFK状態）。 */
public interface AfkPlayer {
    boolean minecrafttweak$isAway();

    void minecrafttweak$setAway(boolean away);
}
