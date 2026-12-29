package com.mcadminpanel.config;

import java.util.ArrayList;
import java.util.List;
import net.minecraftforge.common.ForgeConfigSpec;

public final class ClientConfig {
    private static final String KEY = "mcadminpanel.configuration.";
    public static final int CUSTOM_SLOT_COUNT = 9;

    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.BooleanValue CONFIRM_DANGEROUS;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> QUICK_BAR;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> FAVORITES;
    public static final List<ForgeConfigSpec.ConfigValue<String>> CUSTOM_SLOTS = new ArrayList<>();

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        CONFIRM_DANGEROUS = b
                .comment("Ask for confirmation before kill / kick / de-op.")
                .translation(KEY + "confirmDangerous")
                .define("confirmDangerous", true);
        QUICK_BAR = b
                .comment("Shortcut IDs shown in the quick bar at the top of the panel.")
                .translation(KEY + "quickBar")
                .defineListAllowEmpty(List.of("quickBar"),
                        () -> List.of("gm_survival", "gm_creative", "gm_spectator", "heal_self", "time_day", "weather_clear"),
                        o -> o instanceof String);
        FAVORITES = b
                .comment("Favorite commands (without the leading slash).")
                .translation(KEY + "favorites")
                .defineListAllowEmpty(List.of("favorites"), () -> List.<String>of(), o -> o instanceof String);
        b.comment("Commands bound to the custom shortcut slots (without the leading slash).")
                .translation(KEY + "customSlots")
                .push("customSlots");
        for (int i = 1; i <= CUSTOM_SLOT_COUNT; i++) {
            CUSTOM_SLOTS.add(b.translation(KEY + "customSlot").define("slot" + i, ""));
        }
        b.pop();
        SPEC = b.build();
    }

    private ClientConfig() {
    }

    public static <T> void setAndSave(ForgeConfigSpec.ConfigValue<T> value, T newValue) {
        value.set(newValue);
        value.save();
    }
}
