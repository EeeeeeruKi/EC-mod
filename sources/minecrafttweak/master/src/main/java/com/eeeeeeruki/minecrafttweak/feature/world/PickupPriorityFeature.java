package com.eeeeeeruki.minecrafttweak.feature.world;

import com.eeeeeeruki.minecrafttweak.core.Feature;
import com.eeeeeeruki.minecrafttweak.core.FeatureCategory;

/**
 * アイテムを拾う優先。バニラは、何人かが同時に触れた時はサーバーに先に参加した人が拾う。
 * オンにすると、壊した人・倒した人・落とした人が先に拾う。中身は server/pickup と mixin/pickup。
 */
public class PickupPriorityFeature extends Feature {
    public static PickupPriorityFeature INSTANCE;

    public PickupPriorityFeature() {
        super("pickup_priority", FeatureCategory.WORLD,
                "When players touch an item at the same time, the one who broke the block, killed the mob or dropped the item picks it up (instead of join order).");
        INSTANCE = this;
    }

    @Override
    public boolean available() {
//#if PICKPRIO
        return true;
//#else
        return false;
//#endif
    }

    @Override
    public boolean hostControlled() {
        return true;
    }

    public static boolean on() {
        return INSTANCE != null && INSTANCE.isEnabled();
    }
}
