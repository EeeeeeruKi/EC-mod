package com.eeeeeeruki.minecrafttweak.feature.tweaks;

import com.eeeeeeruki.minecrafttweak.core.Feature;
import com.eeeeeeruki.minecrafttweak.core.FeatureCategory;
import com.eeeeeeruki.minecrafttweak.platform.ModConfigSpec;

/**
 * Mekanism のエネルギーキューブを重ねる機能。
 * Mekanism は Fabric にないので、この版では動かない（機能の番号と設定コードを Forge / NeoForge 版とそろえるために残している）。
 */
public class EnergyCubeStackFeature extends Feature {
    public static EnergyCubeStackFeature INSTANCE;
    public ModConfigSpec.IntValue maxStack;
    public ModConfigSpec.IntValue pickupRange;

    public EnergyCubeStackFeature() {
        super("energy_cube_stack", FeatureCategory.TWEAKS,
                "Mekanism energy cubes of the same tier and the same energy stack. (Mekanism is not available for Fabric, so this does nothing here.)");
        INSTANCE = this;
    }

    /** サーバーで動く機能なので、ほかの人のサーバーではホストの設定に合わせる。 */
    @Override
    public boolean hostControlled() {
        return true;
    }

    @Override
    public boolean available() {
        return false;
    }

    @Override
    protected void addOptions(ModConfigSpec.Builder builder) {
        maxStack = intOption(builder, "max_stack", "How many energy cubes can be stacked (restart needed).", 64, 2, 64);
        pickupRange = intOption(builder, "pickup_range", "When picking up a cube, match cubes whose energy differs by at most this many percent (0 = never on pickup).", 10, 0, 100);
    }
}
