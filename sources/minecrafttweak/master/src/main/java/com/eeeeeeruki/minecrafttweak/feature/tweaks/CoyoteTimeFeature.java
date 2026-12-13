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
 * ジャンプの動き自体は自分の画面（クライアント）で起きるが、使えるかどうかと時間はサーバー（ホスト）が決める。
 * ほかの人のサーバーでは、そのサーバーにこのMODがなければ使えない。
 */
public class CoyoteTimeFeature extends Feature {
    public static CoyoteTimeFeature INSTANCE;
    public ModConfigSpec.IntValue ticks;

    public CoyoteTimeFeature() {
        super("coyote_time", FeatureCategory.TWEAKS,
                "Coyote time: you can still jump for a moment after walking off a ledge.");
        INSTANCE = this;
    }

    /** サーバーが決める機能。ほかの人のサーバーではホストのオン/オフと時間を使う。 */
    @Override
    public boolean hostControlled() {
        return true;
    }

    /** サーバーにこのMODがなければ使えない（設定画面でも変えられない）。 */
    @Override
    public boolean serverDecides() {
        return true;
    }

    /** いまのジャンプできる時間（ティック）。ほかの人のサーバーでは、ホストの値を使う。 */
    public int currentTicks() {
        try {
            return (int) Math.round(com.eeeeeeruki.minecrafttweak.core.HostSettings.number(id(), "ticks", ticks.get()));
        } catch (Exception e) {
            return 5;
        }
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
