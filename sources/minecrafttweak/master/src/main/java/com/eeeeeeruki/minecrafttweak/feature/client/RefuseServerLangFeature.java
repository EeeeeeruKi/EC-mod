package com.eeeeeeruki.minecrafttweak.feature.client;

//#if NEO21
import net.neoforged.bus.api.IEventBus;
//#elif FORGELIKE
import net.minecraftforge.eventbus.api.IEventBus;
//#else
import com.eeeeeeruki.minecrafttweak.platform.IEventBus;
//#endif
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
//#if TEXTRA
        return true;
//#else
        return false;
//#endif
    }

    public static boolean on() {
        return INSTANCE != null && INSTANCE.isEnabledLocally();
    }

    @Override
    public void registerClient(IEventBus modBus) {
//#if TEXTRA
        com.eeeeeeruki.minecrafttweak.client.textra.ServerTranslation.register();
//#endif
    }
}
