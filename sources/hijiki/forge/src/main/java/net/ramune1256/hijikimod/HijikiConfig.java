package net.ramune1256.hijikimod;

import java.util.List;
import net.minecraftforge.common.ForgeConfigSpec;

/** config/hijiki-common.toml */
public final class HijikiConfig {
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.BooleanValue MOBS_ONLY;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> EXCLUDED_ENTITIES;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> EXCLUDED_TAGS;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();
        builder.comment("ひじき豆を右クリックしたときに出るものの設定です。").push("summon");
        MOBS_ONLY = builder
                .comment("false だとTNTや雷なども含めてすべて出ます。true にすると生き物（Mob）だけになります。")
                .define("mobsOnly", false);
        EXCLUDED_ENTITIES = builder
                .comment("出さないエンティティのIDを書いてください。例: [\"minecraft:creeper\", \"minecraft:ghast\"]")
                .defineListAllowEmpty(List.of("excludedEntities"), () -> List.of(), o -> o instanceof String);
        EXCLUDED_TAGS = builder
                .comment("出さないエンティティのタグを書いてください。例: [\"hijiki:summon_blacklist\", \"minecraft:raiders\"]",
                        "hijiki:summon_blacklist にはボス（エンダードラゴン、ウィザー、ウォーデン、エルダーガーディアン）が入っています。")
                .defineListAllowEmpty(List.of("excludedTags"), () -> List.of(), o -> o instanceof String);
        builder.pop();
        SPEC = builder.build();
    }

    private HijikiConfig() {
    }
}
