package com.eeeeeeruki.minecrafttweak.feature.world;

import com.eeeeeeruki.minecrafttweak.core.Feature;
import com.eeeeeeruki.minecrafttweak.core.FeatureCategory;
import com.eeeeeeruki.minecrafttweak.platform.ModConfigSpec;

/**
 * TPSの自動調整。重い時はサーバーのティックの速さ（/tick rate と同じもの）を少し下げて、一定にする。
 * ラグが消えるのではなく、ガクガクが「一定のゆっくり」になる。中身は server/tps と mixin/tps。
 * Minecraft に速さを変える仕組みがある 1.20.3 以降だけ。
 */
public class AutoTpsFeature extends Feature {
    public static AutoTpsFeature INSTANCE;
    public ModConfigSpec.IntValue minTps;
    public ModConfigSpec.BooleanValue notice;

    public AutoTpsFeature() {
        super("auto_tps", FeatureCategory.MANAGEMENT,
                "Automatic TPS: when the server is overloaded, lowers the tick rate a little so the game runs at a steady speed, and returns to 20 when it recovers.");
        INSTANCE = this;
    }

    @Override
    public boolean available() {
//#if AUTOTPS
        return true;
//#else
        return false;
//#endif
    }

    @Override
    public boolean hostControlled() {
        return true;
    }

    @Override
    protected void addOptions(ModConfigSpec.Builder builder) {
        minTps = intOption(builder, "min_tps", "Server: never lower the tick rate below this.", 15, 5, 19);
        notice = boolOption(builder, "notice", "Server: tell operators in chat when the tick rate changes.", true);
    }
}
