package com.eeeeeeruki.minecrafttweak.feature.client;

import com.eeeeeeruki.minecrafttweak.core.Feature;
import com.eeeeeeruki.minecrafttweak.core.FeatureCategory;

/**
 * 表示しない機能 #3。12/24〜12/31 は、Quark と Sophisticated Storage のチェストもプレゼント箱の見た目にする。
 * Sophisticated Storage の強化の枠はそのまま。
 */
public final class ChristmasChestsFeature extends Feature {
    public static final String ID = "christmas_chests";

    public ChristmasChestsFeature() {
        super(ID, FeatureCategory.CLIENT, true,
                "[#3] From 12/24 to 12/31, Quark and Sophisticated Storage chests look like Christmas presents (tier frames stay).\n"
                        + "NeoForge 1.21.1 only.\n"
                        + "12/24〜12/31 は、Quark と Sophisticated Storage のチェストもクリスマスの見た目にします（強化の枠はそのままです）。\n"
                        + "NeoForge 1.21.1 だけで動きます。");
    }

    @Override
    public boolean hiddenFeature() {
        return true;
    }

    @Override
    public boolean available() {
        //#if XMAS
        return true;
        //#else
        return false;
        //#endif
    }
}
