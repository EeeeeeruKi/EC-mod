package com.eeeeeeruki.minecrafttweak.feature.tweaks;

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
 * コヨーテタイム。足場から歩いて落ちたあと、少しのあいだならまだジャンプできる。
 * ジャンプは自分の画面（クライアント）で決まるので、クライアントだけで動く。
 */
public class CoyoteTimeFeature extends Feature {
    public static CoyoteTimeFeature INSTANCE;
    public ModConfigSpec.IntValue ticks;

    public CoyoteTimeFeature() {
        super("coyote_time", FeatureCategory.TWEAKS,
                "Coyote time: you can still jump for a moment after walking off a ledge.");
        INSTANCE = this;
    }

    @Override
    public com.eeeeeeruki.minecrafttweak.core.FeatureSide side() {
        return com.eeeeeeruki.minecrafttweak.core.FeatureSide.CLIENT; // ジャンプは自分の画面で決まる
    }

    @Override
    protected void addOptions(ModConfigSpec.Builder builder) {
        ticks = intOption(builder, "ticks", "How long you can still jump after leaving the ground (ticks, 20 = 1 second).", 5, 1, 20);
    }

    @Override
    public void registerClient(IEventBus modBus) {
        com.eeeeeeruki.minecrafttweak.client.feature.CoyoteTime.register();
    }
}
