package com.eeeeeeruki.minecrafttweak.feature.client;

import com.eeeeeeruki.minecrafttweak.core.Feature;
import com.eeeeeeruki.minecrafttweak.core.FeatureCategory;

/**
 * 表示しない機能 #1。クリスマスのイースターエッグを 12/24〜12/31 までのばす。
 * もともと長い期間のもの（Quark の音、Supplementaries の商人、Railcraft の見た目）はそのまま。
 */
public final class ChristmasExtendFeature extends Feature {
    public static final String ID = "christmas_extend";

    public ChristmasExtendFeature() {
        super(ID, FeatureCategory.CLIENT, true,
                "[#1] Christmas easter eggs last from 12/24 to 12/31 (vanilla chests and splash, Mekanism, Forestry Merry Bee).\n"
                        + "Mekanism's New Year greeting and Christmas machine sounds last until 1/3.\n"
                        + "NeoForge 1.21.1 only.\n"
                        + "クリスマスのイースターエッグを 12/24〜12/31 までのばします（バニラのチェストとタイトルの文字、Mekanism、Forestry の Merry Bee）。\n"
                        + "Mekanism のお正月のあいさつと、クリスマスの機械の音は 1/3 までです。\n"
                        + "NeoForge 1.21.1 だけで動きます。");
    }

    /** 26.12.25b4 の「enabled = false」が残っていてもオンになるように、名前を変える。 */
    @Override
    protected String enabledKey() {
        return "active";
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
