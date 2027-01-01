package com.eeeeeeruki.minecrafttweak.feature.client;

import com.eeeeeeruki.minecrafttweak.core.Feature;
import com.eeeeeeruki.minecrafttweak.core.FeatureCategory;
//#if NEO21
import net.neoforged.bus.api.IEventBus;
//#elif FORGELIKE
import net.minecraftforge.eventbus.api.IEventBus;
//#else
import com.eeeeeeruki.minecrafttweak.platform.IEventBus;
//#endif
import com.eeeeeeruki.minecrafttweak.platform.ModConfigSpec;

/**
 * 明るさ（ガンマ）を、ふつうの上限の 100% より上げる。暗視がなくても暗い所が見える。
 * 描くときだけ値を差しかえるので、自分の「明るさ」の設定は変わらない（client/feature/Gamma と mixin/gamma）。
 * サーバーは、禁止するかと上限を決められる。
 */
public class BrightGammaFeature extends Feature {
    public static BrightGammaFeature INSTANCE;
    public ModConfigSpec.IntValue gamma;

    public BrightGammaFeature() {
        super("bright_gamma", FeatureCategory.CLIENT,
                "Raises the brightness above the normal limit, so you can see in the dark without night vision. Servers can forbid it.");
        INSTANCE = this;
    }

    @Override
    public boolean advantage() {
        return true;
    }

    @Override
    protected void addOptions(ModConfigSpec.Builder builder) {
        gamma = intOption(builder, "gamma", "Brightness (%). 100 is the normal maximum.", 1500, 100, 1500);
    }

    public static boolean on() {
        return INSTANCE != null && INSTANCE.isEnabled();
    }
//#if LEGACY

    @Override
    public void registerClient(IEventBus modBus) {
        com.eeeeeeruki.minecrafttweak.client.feature.Gamma.register();
    }
//#endif
}
