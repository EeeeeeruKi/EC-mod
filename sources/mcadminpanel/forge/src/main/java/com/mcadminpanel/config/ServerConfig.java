package com.mcadminpanel.config;

import net.minecraftforge.common.ForgeConfigSpec;

public final class ServerConfig {
    private static final String KEY = "mcadminpanel.configuration.";

    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.IntValue REQUIRED_PERMISSION_LEVEL;
    public static final ForgeConfigSpec.IntValue SENSITIVE_PERMISSION_LEVEL;
    public static final ForgeConfigSpec.IntValue REFRESH_INTERVAL_TICKS;
    public static final ForgeConfigSpec.BooleanValue NOTIFY_OPS;
    public static final ForgeConfigSpec.BooleanValue ALLOW_SERVER_CONFIG_EDIT;
    public static final ForgeConfigSpec.BooleanValue ALLOW_MOD_FILE_EDIT;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        REQUIRED_PERMISSION_LEVEL = b
                .comment("Permission level required to use the admin panel (1-4).")
                .translation(KEY + "requiredPermissionLevel")
                .defineInRange("requiredPermissionLevel", 2, 1, 4);
        SENSITIVE_PERMISSION_LEVEL = b
                .comment("Permission level required for kick / op / de-op from the panel (vanilla uses 3).")
                .translation(KEY + "sensitivePermissionLevel")
                .defineInRange("sensitivePermissionLevel", 3, 1, 4);
        REFRESH_INTERVAL_TICKS = b
                .comment("How often (in ticks) player data is pushed to open panels.")
                .translation(KEY + "refreshIntervalTicks")
                .defineInRange("refreshIntervalTicks", 20, 5, 200);
        NOTIFY_OPS = b
                .comment("Announce panel actions to other operators, like vanilla commands do.")
                .translation(KEY + "notifyOps")
                .define("notifyOps", true);
        ALLOW_SERVER_CONFIG_EDIT = b
                .comment("Allow editing SERVER-type mod configs from the panel.")
                .translation(KEY + "allowServerConfigEdit")
                .define("allowServerConfigEdit", true);
        ALLOW_MOD_FILE_EDIT = b
                .comment("Allow editing the server's config files of the mods listed in the Popular mods tab.",
                        "Requires sensitivePermissionLevel.")
                .translation(KEY + "allowModFileEdit")
                .define("allowModFileEdit", true);
        SPEC = b.build();
    }

    private ServerConfig() {
    }
}
