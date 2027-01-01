package com.eeeeeeruki.minecrafttweak.feature.world;

import com.eeeeeeruki.minecrafttweak.core.Feature;
import com.eeeeeeruki.minecrafttweak.core.FeatureCategory;
import com.eeeeeeruki.minecrafttweak.core.OtherSection;
//#if NEO21
import net.neoforged.bus.api.IEventBus;
//#elif FORGELIKE
import net.minecraftforge.eventbus.api.IEventBus;
//#else
import com.eeeeeeruki.minecrafttweak.platform.IEventBus;
//#endif

/**
 * スケルトンの仲間（ストレイ・ボグド・ウィザースケルトンなども）が撃った矢を、拾えるようにする。
 * 矢がワールドに出たときに「拾える」にする（mixin/arrow。1.12.2 は legacy/MobTweaks）。
 */
public class ArrowPickupFeature extends Feature {
    public static ArrowPickupFeature INSTANCE;

    public ArrowPickupFeature() {
        super("skeleton_arrow_pickup", FeatureCategory.WORLD,
                "Players can pick up arrows shot by skeletons (including strays, bogged and wither skeletons).");
        INSTANCE = this;
    }

    @Override
    public boolean hostControlled() {
        return true;
    }

    @Override
    public OtherSection otherSection() {
        return OtherSection.FEATURES;
    }

    @Override
    public boolean partialBan() {
        return true;
    }

    @Override
    protected String serverBanKey() {
        return "ban_effect_arrows";
    }

    @Override
    protected String serverBanComment() {
        return "Server: arrows with effects (strays, bogged, parched) cannot be picked up.\n"
                + "サーバー用: 効能付きの矢（ストレイ・ボグド・パーチドが撃った矢）は、拾えないままにします。";
    }

    public static boolean on() {
        return INSTANCE != null && INSTANCE.isEnabled();
    }

    /** 撃ったモブ（getDescriptionId の値）の矢を、サーバーの禁止設定で拾えないままにするか。 */
    public static boolean banned(String shooter) {
        return INSTANCE != null && INSTANCE.serverBanLocally()
                && ("entity.minecraft.stray".equals(shooter) || "entity.minecraft.bogged".equals(shooter)
                || "entity.minecraft.parched".equals(shooter));
    }
//#if LEGACY

    @Override
    public void register(IEventBus modBus) {
        com.eeeeeeruki.minecrafttweak.legacy.MobTweaks.register();
    }
//#endif
}
