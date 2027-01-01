package com.eeeeeeruki.minecrafttweak.feature.client;

import com.eeeeeeruki.minecrafttweak.core.Feature;
import com.eeeeeeruki.minecrafttweak.core.FeatureCategory;
import com.eeeeeeruki.minecrafttweak.platform.IEventBus;

/** クイックチャット。キー（最初は Y）で登録した文の一覧を開き、選ぶとすぐチャットに送る。クライアントだけで動く。 */
public class QuickChatFeature extends Feature {
    public static QuickChatFeature INSTANCE;

    public QuickChatFeature() {
        super("quick_chat", FeatureCategory.CLIENT,
                "Press a key (Y by default) to open your saved messages and send one to chat with a click or a number key.");
        INSTANCE = this;
    }

    public static boolean on() {
        return INSTANCE != null && INSTANCE.isEnabled();
    }

    @Override
    public void registerClient(IEventBus modBus) {
        com.eeeeeeruki.minecrafttweak.client.feature.QuickChat.register();
    }
}
