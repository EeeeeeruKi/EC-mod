package com.eeeeeeruki.minecrafttweak.feature.client;

import com.eeeeeeruki.minecrafttweak.platform.IEventBus;
import com.eeeeeeruki.minecrafttweak.core.Feature;
import com.eeeeeeruki.minecrafttweak.core.FeatureCategory;

/** オンにすると、サーバーが訳した日本語を使わない。 */
public class RefuseServerLangFeature extends Feature {
    public static RefuseServerLangFeature INSTANCE;

    public RefuseServerLangFeature() {
        super("refuse_server_lang", FeatureCategory.CLIENT, "Do not use Japanese text sent by the server.");
        INSTANCE = this;
    }

    @Override
    public boolean available() {
        return false;
    }

    public static boolean on() {
        return INSTANCE != null && INSTANCE.isEnabledLocally();
    }

    @Override
    public void registerClient(IEventBus modBus) {
    }
}
