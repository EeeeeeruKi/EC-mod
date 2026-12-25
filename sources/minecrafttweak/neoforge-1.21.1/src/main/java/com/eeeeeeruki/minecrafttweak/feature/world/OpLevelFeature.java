package com.eeeeeeruki.minecrafttweak.feature.world;

import com.eeeeeeruki.minecrafttweak.core.Feature;
import com.eeeeeeruki.minecrafttweak.core.FeatureCategory;
import net.neoforged.bus.api.IEventBus;

/** 専用サーバーの /op で、渡すOPのレベル（1〜4）を選べるようにする。中身は server/op/OpLevelCommand。 */
public class OpLevelFeature extends Feature {
    public static OpLevelFeature INSTANCE;

    public OpLevelFeature() {
        super("op_level", FeatureCategory.WORLD,
                "Lets you choose the level when you op someone on a dedicated server: /op <player> <1-4>. You cannot give a level above your own.");
        INSTANCE = this;
    }

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public boolean hostControlled() {
        return true;
    }

    @Override
    public void register(IEventBus modBus) {
        com.eeeeeeruki.minecrafttweak.server.op.OpLevelCommand.init();
    }

    /** サーバーでの設定（コマンドはサーバーでだけ動く） */
    public static boolean on() {
        return INSTANCE != null && INSTANCE.available() && INSTANCE.isEnabledLocally();
    }
}
