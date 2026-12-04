package com.eeeeeeruki.minecrafttweak.feature.client;

import com.eeeeeeruki.minecrafttweak.core.Feature;
import com.eeeeeeruki.minecrafttweak.core.FeatureCategory;

/**
 * 設定ボタンを隠す。タイトル画面とポーズ画面の、このMODの設定ボタン（コンパレーターの絵）を出さない。
 * 設定は MOD 一覧の「設定」と、Quark のメニュー（q）のボタンから開ける。中身は client/TitleScreenButton。
 */
public class HideSettingsButtonFeature extends Feature {
    public static HideSettingsButtonFeature INSTANCE;

    public HideSettingsButtonFeature() {
        super("hide_settings_button", FeatureCategory.CLIENT,
                "Hides this mod's settings button on the title screen and the pause screen.");
        INSTANCE = this;
    }

    public static boolean hidden() {
        return INSTANCE != null && INSTANCE.isEnabled();
    }
}
