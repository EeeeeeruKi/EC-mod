package io.github.eeeeeeruki.moreae2block;

import net.neoforged.neoforge.common.ModConfigSpec;

/** config/moreae2block-common.toml */
public final class MabConfig {
    public static final ModConfigSpec SPEC;

    public static final ModConfigSpec.IntValue FE_PER_ITEM;
    public static final ModConfigSpec.IntValue FE_PER_COMPONENT_BYTE;
    public static final ModConfigSpec.IntValue MAX_OUTPUT_PER_SIDE;

    public static final ModConfigSpec.DoubleValue SU_PER_ITEM;
    public static final ModConfigSpec.IntValue MAX_SU;
    public static final ModConfigSpec.IntValue AVERAGE_TICKS;

    static {
        var b = new ModConfigSpec.Builder();

        b.comment("FEコンデンサーの設定です。 / FE Condenser").push("fe_condenser");
        FE_PER_ITEM = b
                .comment("アイテム1個・液体1バケツあたりのFEです。",
                        "FE gained per item, or per bucket of fluid.")
                .defineInRange("fePerItem", 1, 1, 1_000_000);
        FE_PER_COMPONENT_BYTE = b
                .comment("ストレージコンポーネント1バイトあたりの容量（FE）です。8でAE2のマターコンデンサーと同じになります。",
                        "FE capacity per byte of the storage component. 8 matches the Matter Condenser.")
                .defineInRange("fePerComponentByte", 8, 1, 1_000_000);
        MAX_OUTPUT_PER_SIDE = b
                .comment("1回に送り出せるFEの上限です。自動の送電は、1面につき1tickに1回送ります。",
                        "Maximum FE per transfer. Auto-output makes one transfer per side and tick.")
                .defineInRange("maxOutputPerSide", Integer.MAX_VALUE, 1, Integer.MAX_VALUE);
        b.pop();

        b.comment("回転コンバーターの設定です（Createがある時だけ使います）。 / Rotation Converter (needs Create)")
                .push("rotation_converter");
        SU_PER_ITEM = b
                .comment("毎秒1個（液体は毎秒1バケツ）入れた時の応力（SU）です。",
                        "Stress capacity (SU) for each item, or bucket of fluid, received per second.")
                .defineInRange("suPerItemPerSecond", 16.0, 0.01, 1_000_000.0);
        MAX_SU = b
                .comment("応力（SU）の上限です。上限に届く量より多くは受け取りません。",
                        "Maximum stress capacity (SU). Input beyond this rate is refused.")
                .defineInRange("maxStress", 16_384, 1, 16_777_216);
        AVERAGE_TICKS = b
                .comment("搬入量を平均する長さ（tick）です。短くすると早く反応しますが、応力が揺れやすくなります。",
                        "Number of ticks the input rate is averaged over. Shorter reacts faster but fluctuates more.")
                .defineInRange("averageTicks", 40, 10, 200);
        b.pop();

        SPEC = b.build();
    }

    private MabConfig() {
    }
}
