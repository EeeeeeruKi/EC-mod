package com.eeeeeeruki.minecrafttweak.feature.client;

import com.eeeeeeruki.minecrafttweak.core.Feature;
import com.eeeeeeruki.minecrafttweak.core.FeatureCategory;
import com.eeeeeeruki.minecrafttweak.platform.ModConfigSpec;
//#if NEO21
import net.neoforged.bus.api.IEventBus;
//#elif FORGELIKE
import net.minecraftforge.eventbus.api.IEventBus;
//#else
import com.eeeeeeruki.minecrafttweak.platform.IEventBus;
//#endif

/** クイックチャット。キー（最初は Y）で登録した文の一覧を開き、選ぶとすぐチャットに送る。クライアントだけで動く。 */
public class QuickChatFeature extends Feature {
    public static QuickChatFeature INSTANCE;

    public ModConfigSpec.DoubleValue settingsDelay;

    public QuickChatFeature() {
        super("quick_chat", FeatureCategory.CLIENT,
                "Hold a key (Y by default) to show a wheel of saved messages, and release it over one to send it.");
        INSTANCE = this;
    }

    public static boolean on() {
        return INSTANCE != null && INSTANCE.isEnabled();
    }

    @Override
    protected void addOptions(ModConfigSpec.Builder builder) {
        settingsDelay = doubleOption(builder, "settings_delay",
                "Seconds to keep the cursor on the settings button of the wheel before the editor opens.", 1.0, 0.2, 5.0);
        localOption();
    }

    @Override
    public void registerClient(IEventBus modBus) {
        com.eeeeeeruki.minecrafttweak.client.feature.QuickChat.register();
    }
}
