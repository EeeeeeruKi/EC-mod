package com.eeeeeeruki.minecrafttweak.feature.tweaks;

import com.eeeeeeruki.minecrafttweak.core.Feature;
import com.eeeeeeruki.minecrafttweak.core.FeatureCategory;
import com.eeeeeeruki.minecrafttweak.platform.ModConfigSpec;

/**
 * 経験値オーブを拾う間の待ち時間を短くする。
 * （1.12.2 版: プレイヤーの xpCooldown を毎 tick 縮める。動かしているのは legacy/LegacyHandlers）
 */
public class XpPickupFeature extends Feature {
    public static XpPickupFeature INSTANCE;
    public ModConfigSpec.IntValue delay;

    public XpPickupFeature() {
        super("xp_pickup", FeatureCategory.TWEAKS,
                "Shortens the wait between picking up experience orbs.");
        INSTANCE = this;
    }

    /** サーバーで動く機能なので、ほかの人のサーバーではホストの設定に合わせる。 */
    @Override
    public boolean hostControlled() {
        return true;
    }

    /** サーバーで動く機能なので、ほかの人のサーバーでは自分の設定を使わず、サーバーにこのMODがなければ動かさない。 */
    @Override
    public boolean serverDecides() {
        return true;
    }

    @Override
    protected void addOptions(ModConfigSpec.Builder builder) {
        delay = intOption(builder, "delay", "Ticks to wait between orbs (vanilla: 2).", 0, 0, 2);
    }
}
