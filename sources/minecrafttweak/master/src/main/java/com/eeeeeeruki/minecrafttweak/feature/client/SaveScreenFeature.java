package com.eeeeeeruki.minecrafttweak.feature.client;

import com.eeeeeeruki.minecrafttweak.core.Feature;
import com.eeeeeeruki.minecrafttweak.core.FeatureCategory;
import com.eeeeeeruki.minecrafttweak.platform.ModConfigSpec;

/**
 * ワールドの保存画面（シングルプレイで抜けるとき）。いま何をしているかを最近のものから表示し、
 * しばらくたったら「もう一度保存」と「強制終了」のボタンを押せるようにする。
 */
public class SaveScreenFeature extends Feature {
    public static SaveScreenFeature INSTANCE;
    public ModConfigSpec.IntValue retryDelay;
    public ModConfigSpec.IntValue forceDelay;
    public ModConfigSpec.IntValue activityLines;
    public ModConfigSpec.IntValue stopTimeout;

    public SaveScreenFeature() {
        super("save_screen", FeatureCategory.CLIENT,
                "Saving world screen: shows what is being saved, and adds \"Save again\" and \"Force quit\" buttons.");
        INSTANCE = this;
    }

    @Override
    public boolean available() {
//#if SAVESCREEN
        return true;
//#else
        return false;
//#endif
    }

    @Override
    protected void addOptions(ModConfigSpec.Builder builder) {
        retryDelay = intOption(builder, "retry_delay", "Seconds before \"Save again\" can be pressed.", 5, 0, 600);
        forceDelay = intOption(builder, "force_delay", "Seconds before \"Force quit\" can be pressed.", 15, 0, 600);
        stopTimeout = intOption(builder, "stop_timeout", "After \"Force quit\", seconds to wait for saving to stop before giving up and leaving anyway.", 5, 1, 120);
        activityLines = intOption(builder, "activity_lines", "How many recent steps to show above \"Saving world\".", 3, 0, 10);
    }

    public static boolean on() {
        return INSTANCE != null && INSTANCE.available() && INSTANCE.isEnabled();
    }
}
