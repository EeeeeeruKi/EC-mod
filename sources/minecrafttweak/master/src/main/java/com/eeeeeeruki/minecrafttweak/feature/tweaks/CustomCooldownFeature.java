package com.eeeeeeruki.minecrafttweak.feature.tweaks;

import com.eeeeeeruki.minecrafttweak.core.Feature;
import com.eeeeeeruki.minecrafttweak.core.FeatureCategory;
import com.eeeeeeruki.minecrafttweak.platform.ModConfigSpec;

/**
 * カスタムクールダウン。クールダウンの長さを種類ごとに 0.0〜50.9 倍にする（1.0 でそのまま、0.0 でなし）。
 * - アイテム: エンダーパール・コーラスフルーツ・盾（斧で崩されたとき）など、アイテムに付くクールダウン（サーバーで決める）
 * - 武器: 攻撃の溜め（攻撃速度から決まる、次に全力で殴れるまでの時間）
 * - 敵: mob の近接攻撃の間隔、弓・遠距離攻撃の間隔
 * 中身は mixin/cooldown の各 mixin。
 */
public class CustomCooldownFeature extends Feature {
    public static CustomCooldownFeature INSTANCE;
    /**
     * クライアントで、つないでいるサーバーにこのMODがあるか（クライアントの設定のときに差しかえる）。
     * サーバーにないときは、武器の溜めをクライアントだけ変えると見た目がずれるので、クライアントでは変えない。
     */
    public static java.util.function.BooleanSupplier clientServerHasMod = () -> true;
    public ModConfigSpec.DoubleValue item;
    public ModConfigSpec.DoubleValue weapon;
    public ModConfigSpec.DoubleValue mob;

    public CustomCooldownFeature() {
        super("custom_cooldown", FeatureCategory.TWEAKS,
                "Multiplies cooldowns by type (0.0 to 50.9; 1.0 = unchanged, 0.0 = none): player item cooldowns, player weapon attack cooldown, and mob attack intervals.");
        INSTANCE = this;
    }

    /** サーバーで動く機能なので、ほかの人のサーバーではホストの設定に合わせる。 */
    @Override
    public boolean hostControlled() {
        return true;
    }

    /** クールダウンはサーバーが決める。ほかの人のサーバーでは自分の設定を使わず、サーバーにこのMODがなければ動かさない。 */
    @Override
    public boolean serverDecides() {
        return true;
    }

    @Override
//#if NEO21
    public void registerClient(net.neoforged.bus.api.IEventBus modBus) {
//#elif FORGELIKE
    public void registerClient(net.minecraftforge.eventbus.api.IEventBus modBus) {
//#else
    public void registerClient(com.eeeeeeruki.minecrafttweak.platform.IEventBus modBus) {
//#endif
        clientServerHasMod = com.eeeeeeruki.minecrafttweak.client.feature.LongChat::serverSupports;
    }

    @Override
    protected void addOptions(ModConfigSpec.Builder builder) {
        item = doubleOption(builder, "item", "Multiplier for item cooldowns (ender pearl, chorus fruit, shield, ...).", 1.0, 0.0, 50.9);
        weapon = doubleOption(builder, "weapon", "Multiplier for the player's weapon attack cooldown.", 1.0, 0.0, 50.9);
        mob = doubleOption(builder, "mob", "Multiplier for the attack interval of mobs (melee, bow and ranged attacks).", 1.0, 0.0, 50.9);
    }

    /** 倍率。ほかの人のサーバーに入っている間は、ホストの値を使う。 */
    private static double get(ModConfigSpec.DoubleValue v, String optionId) {
        if (INSTANCE == null || !INSTANCE.isEnabled() || v == null) {
            return 1.0;
        }
        try {
            return com.eeeeeeruki.minecrafttweak.core.HostSettings.number(INSTANCE.id(), optionId, v.get());
        } catch (Exception e) {
            return 1.0;
        }
    }

    public static double itemMultiplier() {
        return INSTANCE == null ? 1.0 : get(INSTANCE.item, "item");
    }

    public static double weaponMultiplier() {
        return INSTANCE == null ? 1.0 : get(INSTANCE.weapon, "weapon");
    }

    public static double mobMultiplier() {
        return INSTANCE == null ? 1.0 : get(INSTANCE.mob, "mob");
    }

    /** ティック数に倍率をかける（四捨五入。0 より大きい元の値は、0 倍のときだけ 0 にする）。 */
    public static int scale(int ticks, double multiplier) {
        if (multiplier == 1.0) {
            return ticks;
        }
        if (multiplier <= 0.0) {
            return 0;
        }
        long v = Math.round(ticks * multiplier);
        if (ticks > 0 && v < 1) {
            v = 1;
        }
        return (int) Math.min(Integer.MAX_VALUE, v);
    }
}
