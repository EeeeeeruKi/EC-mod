package com.eeeeeeruki.minecrafttweak.feature.world;

//#if NEO21
import net.neoforged.bus.api.IEventBus;
//#elif FORGELIKE
import net.minecraftforge.eventbus.api.IEventBus;
//#else
import com.eeeeeeruki.minecrafttweak.platform.IEventBus;
//#endif
import com.eeeeeeruki.minecrafttweak.core.Feature;
import com.eeeeeeruki.minecrafttweak.core.FeatureCategory;
import com.eeeeeeruki.minecrafttweak.platform.ModConfigSpec;

/** サーバーでの自動翻訳。中身は server/translate。キーは暗号化してコンフィグに残す。 */
public class ServerTranslateFeature extends Feature {
    public static ServerTranslateFeature INSTANCE;
    public ModConfigSpec.ConfigValue<String> userId;
    public ModConfigSpec.ConfigValue<String> apiKey;
    public ModConfigSpec.ConfigValue<String> apiSecret;
    public ModConfigSpec.IntValue perLaunch;

    public ServerTranslateFeature() {
        super("server_translate", FeatureCategory.MANAGEMENT,
                "Automatic translation (server): the server creates Japanese text for mods without it using NICT TexTra "
                        + "(non-commercial, your own API key) and sends it to players. Powered by NICT");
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

    @Override
    public boolean hostControlled() {
        return true;
    }

    @Override
    protected void addOptions(ModConfigSpec.Builder builder) {
        userId = stringOption(builder, "user_id", "Server: TexTra user ID. Stored encrypted.", "");
        secretOption();
        apiKey = stringOption(builder, "api_key", "Server: TexTra API key. Stored encrypted.", "");
        secretOption();
        apiSecret = stringOption(builder, "api_secret", "Server: TexTra API secret. Stored encrypted.", "");
        secretOption();
        perLaunch = intOption(builder, "per_launch",
                "Server: maximum number of texts sent to TexTra after each start.", 2000, 100, 20000);
    }

    @Override
    public void register(IEventBus modBus) {
//#if TEXTRA
        com.eeeeeeruki.minecrafttweak.network.TranslationNetwork.register(modBus);
        com.eeeeeeruki.minecrafttweak.server.translate.ServerTranslate.init();
//#endif
    }
}
