package com.eeeeeeruki.minecrafttweak.feature.fixes;

import com.eeeeeeruki.minecrafttweak.core.Feature;
import com.eeeeeeruki.minecrafttweak.core.FeatureCategory;

/**
 * Deep Aether のボス「EOTS」のクラッシュ修正（最初からオン）。
 * 攻撃の途中で狙う相手がいなくなると、いない相手を動かそうとしてサーバーが止まるのをよける。
 * Deep Aether は Fabric にないので、この版では動かない（機能の番号をそろえるために残している）。
 */
public class DeepAetherEotsFixFeature extends Feature {
    public static DeepAetherEotsFixFeature INSTANCE;

    public DeepAetherEotsFixFeature() {
        super("deep_aether_eots_fix", FeatureCategory.FIXES, true,
                "Fixes a server crash in Deep Aether when the EOTS boss loses its target in the middle of an attack.");
        INSTANCE = this;
    }

    @Override
    public boolean available() {
        return false;
    }

    public static boolean active() {
        return INSTANCE == null || INSTANCE.isEnabled();
    }
}
