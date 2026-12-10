//#file-if CHATX
package com.eeeeeeruki.minecrafttweak.chat.api;

import com.eeeeeeruki.minecrafttweak.feature.client.ChatExtrasFeature;

/**
 * ほかのmod（Call AI）から使う入口。
 * Call AI は、AI への指示の「マークダウンは使わない」の行を、ここで返す文に置きかえる。
 */
public final class ChatExtrasApi {
    private ChatExtrasApi() {
    }

    /** AI への指示の、書き方の行（チャットの追加機能の太字などがオフなら null）。 */
    public static String aiPrompt() {
        if (ChatExtrasFeature.INSTANCE == null || !ChatExtrasFeature.INSTANCE.isEnabledLocally()) {
            return null;
        }
        try {
            if (!ChatExtrasFeature.INSTANCE.markdown.get()) {
                return null;
            }
            String s = ChatExtrasFeature.INSTANCE.aiPrompt.get();
            return s == null || s.isBlank() ? null : s;
        } catch (RuntimeException e) {
            return null;
        }
    }
}
