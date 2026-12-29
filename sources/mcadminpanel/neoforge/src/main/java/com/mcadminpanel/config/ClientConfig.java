package com.mcadminpanel.config;

import java.util.ArrayList;
import java.util.List;
import net.neoforged.neoforge.common.ModConfigSpec;

public final class ClientConfig {
    private static final String KEY = "mcadminpanel.configuration.";
    public static final int CUSTOM_SLOT_COUNT = 9;

    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue CONFIRM_DANGEROUS;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> QUICK_BAR;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> FAVORITES;
    public static final List<ModConfigSpec.ConfigValue<String>> CUSTOM_SLOTS = new ArrayList<>();

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        CONFIRM_DANGEROUS = b
                .comment("Ask for confirmation before kill / kick / de-op.")
                .translation(KEY + "confirmDangerous")
                .define("confirmDangerous", true);
        QUICK_BAR = b
                .comment("Shortcut IDs shown in the quick bar at the top of the panel.")
                .translation(KEY + "quickBar")
                .defineListAllowEmpty("quickBar",
                        List.of("gm_survival", "gm_creative", "gm_spectator", "heal_self", "time_day", "weather_clear"),
                        () -> "", o -> o instanceof String);
        FAVORITES = b
                .comment("Favorite commands (without the leading slash).")
                .translation(KEY + "favorites")
                .defineListAllowEmpty("favorites", List.of(), () -> "", o -> o instanceof String);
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

    public static <T> void setAndSave(ModConfigSpec.ConfigValue<T> value, T newValue) {
        value.set(newValue);
        value.save();
    }
}
