package com.eeeeeeruki.minecrafttweak.feature.world;

import com.eeeeeeruki.minecrafttweak.core.Feature;
import com.eeeeeeruki.minecrafttweak.core.FeatureCategory;
import com.eeeeeeruki.minecrafttweak.core.OtherSection;
//#if not LEGACY
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
//#endif

/**
 * 倒れている途中（体力が0になってから消えるまで）のモブの当たり判定をなくす。中身は mixin/dying（1.12.2 は legacy/MobTweaks）。
 * - ほかのエンティティ: 押さない・触れない。攻撃や矢は通りぬける。
 * - ブロック: 畑や亀の卵を踏まない。感圧板やトリップワイヤーを反応させない。その場所にブロックを置ける。
 * - 地面には今までどおり乗る（落ちていかない）。モブが起こす爆発や、ブロックを壊す動きは止めない。
 * プレイヤーは対象にしない。
 */
public class DyingHitboxFeature extends Feature {
    public static DyingHitboxFeature INSTANCE;

    public DyingHitboxFeature() {
        super("dying_mob_no_hitbox", FeatureCategory.WORLD,
                "Mobs lose their hitbox while their death animation plays: they do not push or block anything, trample farmland or press plates. They still stand on the ground, and blocks they destroy are not protected.");
        INSTANCE = this;
    }

    /** 押し合いや、クリックの通りぬけは両側で計算するので、サーバーの設定に合わせる。 */
    @Override
    public boolean hostControlled() {
        return true;
    }

    @Override
    public OtherSection otherSection() {
        return OtherSection.FEATURES;
    }
//#if not LEGACY

    /** 当たり判定をなくすモブか（毎 tick 何度も呼ばれるので、軽いものから見る）。 */
    public static boolean ghost(Entity entity) {
        return entity instanceof Mob && ((Mob) entity).isDeadOrDying() && INSTANCE != null && INSTANCE.isEnabled();
    }
//#else

    @Override
    public void register(com.eeeeeeruki.minecrafttweak.platform.IEventBus modBus) {
        com.eeeeeeruki.minecrafttweak.legacy.MobTweaks.register();
    }
//#endif
}
