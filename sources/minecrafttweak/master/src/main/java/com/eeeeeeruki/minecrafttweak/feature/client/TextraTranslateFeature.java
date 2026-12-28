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
import com.eeeeeeruki.minecrafttweak.platform.ModConfigSpec;

/**
 * 日本語がないmodの en_us.json を、NICT の「みんなの自動翻訳＠TexTra」で翻訳して ja_jp.json を作る。
 * 中身は client/textra。APIキーは使う人が自分で取ったものを入れる（このMODには入れない）。
 */
public class TextraTranslateFeature extends Feature {
    public static TextraTranslateFeature INSTANCE;
    public ModConfigSpec.ConfigValue<String> userId;
    public ModConfigSpec.ConfigValue<String> apiKey;
    public ModConfigSpec.ConfigValue<String> apiSecret;
    public ModConfigSpec.IntValue perLaunch;

    public TextraTranslateFeature() {
        super("textra_translate", FeatureCategory.CLIENT,
                "Creates ja_jp.json for mods without Japanese by sending their English text to NICT TexTra, "
                        + "an unrelated non-commercial service. Needs your own TexTra API key. Powered by NICT");
        INSTANCE = this;
    }

    /** 設定画面では「サーバー」の側に出す。動くのは自分のPCだけで、サーバーにこのMODがなくても使える。 */
    @Override
    public com.eeeeeeruki.minecrafttweak.core.FeatureSide side() {
        return com.eeeeeeruki.minecrafttweak.core.FeatureSide.SERVER;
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
    protected void addOptions(ModConfigSpec.Builder builder) {
        userId = stringOption(builder, "user_id", "Your TexTra user ID. Not included in settings codes.", "");
        secretOption();
        localOption();
        apiKey = stringOption(builder, "api_key", "Your TexTra API key. Not included in settings codes.", "");
        secretOption();
        localOption();
        apiSecret = stringOption(builder, "api_secret", "Your TexTra API secret. Not included in settings codes.", "");
        secretOption();
        localOption();
        perLaunch = intOption(builder, "per_launch",
                "Maximum number of texts sent to TexTra in one game session.", 2000, 100, 20000);
        localOption();
    }

    @Override
    public void registerClient(IEventBus modBus) {
//#if TEXTRA
        com.eeeeeeruki.minecrafttweak.client.textra.TextraTranslator.register(this, modBus);
//#endif
    }
}
