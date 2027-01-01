package com.eeeeeeruki.minecrafttweak.feature.client;

import com.eeeeeeruki.minecrafttweak.core.Feature;
import com.eeeeeeruki.minecrafttweak.core.FeatureCategory;
//#if NEO21
import net.neoforged.bus.api.IEventBus;
//#elif FORGELIKE
import net.minecraftforge.eventbus.api.IEventBus;
//#else
import com.eeeeeeruki.minecrafttweak.platform.IEventBus;
//#endif
import com.eeeeeeruki.minecrafttweak.platform.ModConfigSpec;

/**
 * フリーカメラ。キー（最初は F6）か /freecam で、体をその場に残してカメラだけを動かす。もう一度押すか打つと戻る。
 * サーバーは、禁止するかと、体からの距離・速さの上限を決められる。
 */
public class FreecamFeature extends Feature {
    public static FreecamFeature INSTANCE;
    public ModConfigSpec.IntValue distance;
    public ModConfigSpec.IntValue speed;
    public ModConfigSpec.BooleanValue stopOnDamage;

    public FreecamFeature() {
        super("freecam", FeatureCategory.CLIENT,
                "Press a key (F6 by default) or type /freecam to fly the camera away from your body, and again to return. Servers can forbid it.");
        INSTANCE = this;
    }

    @Override
    public boolean advantage() {
        return true;
    }

    @Override
    protected void addOptions(ModConfigSpec.Builder builder) {
        distance = intOption(builder, "distance", "How far the camera can go from your body (blocks).", 64, 1, 256);
        speed = intOption(builder, "speed", "Camera speed (blocks per second).", 12, 1, 60);
        stopOnDamage = boolOption(builder, "stop_on_damage", "Return to your body when you take damage.", true);
    }

    public static boolean on() {
        return INSTANCE != null && INSTANCE.isEnabled();
    }

    @Override
    public void registerClient(IEventBus modBus) {
        com.eeeeeeruki.minecrafttweak.client.feature.Freecam.register();
    }
}
