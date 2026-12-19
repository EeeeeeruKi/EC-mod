//#file-if CHATX
package com.eeeeeeruki.minecrafttweak.chat;

import net.minecraft.network.chat.PlayerChatMessage;

import java.util.UUID;

/** プレイヤーのチャットの見分け方（送った人・salt・時刻）。版で書き方が違うところをまとめる。 */
public final class ChatKeys {
    private ChatKeys() {
    }

    public static UUID sender(PlayerChatMessage m) {
//#if MC>=11903
        return m.sender();
//#else
        return m.signedHeader().sender();
//#endif
    }

    public static String body(PlayerChatMessage m) {
//#if MC>=11903
        return m.signedContent();
//#else
        return m.signedContent().plain();
//#endif
    }

    /** サーバーとのやりとりの印（チャットの画像の送り道を借りる） */
    public static final String DATA_ID = "@chatx";

    public static String key(PlayerChatMessage m) {
        return key(sender(m), m.salt(), m.timeStamp().toEpochMilli());
    }

    /**
     * 見分け（送った人:salt:時刻）。サーバーでも使うので、ここに置く
     * （クライアント専用の ChatExtras を呼ぶと、専用サーバーでクラスが読めずにチャットが止まる）。
     */
    public static String key(UUID sender, long salt, long time) {
        return sender + ":" + salt + ":" + time;
    }
}
