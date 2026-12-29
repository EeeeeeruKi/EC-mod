package com.eeeeeeruki.minecrafttweak.feature.fixes;

import com.eeeeeeruki.minecrafttweak.core.Feature;
import com.eeeeeeruki.minecrafttweak.core.FeatureCategory;

/**
 * Deep Aether のボス「EOTS」のクラッシュ修正（最初からオン）。
 * 攻撃の途中で狙う相手がいなくなると、いない相手を動かそうとしてサーバーが止まるのをよける。
 * 中身は mixin/compat/DeepAetherEotsGoalMixin（DEEP_AETHER の版だけ）。ほかの版では何もしない（機能の番号をそろえるために残している）。
 */
public class DeepAetherEotsFixFeature extends Feature {
    public static DeepAetherEotsFixFeature INSTANCE;

    public DeepAetherEotsFixFeature() {
        super("deep_aether_eots_fix", FeatureCategory.FIXES, true,
                "[#2] Fixes a server crash in Deep Aether when the EOTS boss loses its target in the middle of an attack.\n"
                        + "Does nothing without Deep Aether.\n"
                        + "Deep Aether のボス「EOTS」が、攻撃の途中で狙う相手を失ったときのクラッシュを防ぎます。\n"
                        + "Deep Aether がないときは何もしません。");
        INSTANCE = this;
    }

    /** 表示しない機能 #2。 */
    @Override
    public boolean hiddenFeature() {
        return true;
    }

    @Override
    public boolean keepsNumber() {
        return true;
    }

    /** サーバーで動く機能なので、ほかの人のサーバーではホストの設定に合わせる。 */
    @Override
    public boolean hostControlled() {
        return true;
    }

//#if not DEEP_AETHER
    @Override
    public boolean available() {
        return false;
    }

//#endif
    public static boolean active() {
        return INSTANCE == null || INSTANCE.isEnabled();
    }
}
