package com.eeeeeeruki.minecrafttweak.paper;

import com.google.gson.JsonObject;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

import java.nio.charset.StandardCharsets;

/** config.yml の読み書きと、twEEk（mod 版）へ送る「ホストの設定」。 */
final class Settings {
    /** twEEk で「サーバーの設定に合わせる」機能（mod 版の hostControlled と同じ） */
    private static final String[] HOST_CONTROLLED = {"xp_pickup", "custom_cooldown", "custom_spawn", "longer_chat", "chat_images", "dice_bot", "chat_extras",
            "dying_mob_no_hitbox", "skeleton_arrow_pickup", "section_codes", "command_level", "chat_files"};
    /** サーバーが禁止できる機能（mod 版の bannable と同じ）と、上限を決められる設定・その最大。 */
    private static final String[][] LIMITS = {{"streamer_mode"}, {"compact_toasts"}, {"inventory_peek"}, {"bright_gamma", "gamma", "1500"}, {"freecam", "distance", "256", "speed", "60"}};

    private final FileConfiguration config;

    Settings(FileConfiguration config) {
        this.config = config;
    }

    private ConfigurationSection feature(String id) {
        return config.getConfigurationSection("features." + id);
    }

    boolean on(String id) {
        ConfigurationSection s = feature(id);
        return s != null && s.getBoolean("enabled", false);
    }

    boolean bool(String id, String key, boolean def) {
        ConfigurationSection s = feature(id);
        return s == null ? def : s.getBoolean(key, def);
    }

    int integer(String id, String key, int def, int min, int max) {
        ConfigurationSection s = feature(id);
        int v = s == null ? def : s.getInt(key, def);
        return Math.max(min, Math.min(max, v));
    }

    double number(String id, String key, double def, double min, double max) {
        ConfigurationSection s = feature(id);
        double v = s == null ? def : s.getDouble(key, def);
        return Math.max(min, Math.min(max, v));
    }

    String text(String id, String key, String def) {
        ConfigurationSection s = feature(id);
        String v = s == null ? null : s.getString(key);
        return v == null || v.isBlank() ? def : v.trim();
    }

    /** mod 版の HostSettings.build と同じ形（{"機能": {"on": true, "o": {"設定": "t" / "f" / 数字}}}）。文字の設定は送らない。 */
    byte[] hostSettings() {
        JsonObject root = new JsonObject();
        for (String id : HOST_CONTROLLED) {
            ConfigurationSection s = feature(id);
            if (s == null) {
                continue;
            }
            JsonObject o = new JsonObject();
            o.addProperty("on", s.getBoolean("enabled", false));
            JsonObject opts = new JsonObject();
            for (String key : s.getKeys(false)) {
                if (key.equals("enabled")) {
                    continue;
                }
                Object v = s.get(key);
                if (v instanceof Boolean b) {
                    opts.addProperty(key, b ? "t" : "f");
                } else if (v instanceof Number n) {
                    opts.addProperty(key, n instanceof Double || n instanceof Float ? String.valueOf(n.doubleValue()) : String.valueOf(n.longValue()));
                }
            }
            o.add("o", opts);
            root.add(id, o);
        }
        for (String[] limit : LIMITS) {
            JsonObject o = new JsonObject();
            o.addProperty("on", !bool(limit[0], "server_ban", false));
            JsonObject caps = new JsonObject();
            for (int i = 1; i < limit.length; i += 2) {
                String key = "server_max_" + limit[i];
                int max = Integer.parseInt(limit[i + 1]);
                caps.addProperty(key, String.valueOf(integer(limit[0], key, max, 1, max)));
            }
            o.add("o", caps);
            root.add(limit[0] + "@limit", o);
        }
        // 効能付き矢の回収の禁止（mod 版の ArrowPickupFeature の partialBan と同じ）
        JsonObject arrows = new JsonObject();
        arrows.addProperty("on", !bool("skeleton_arrow_pickup", "ban_effect_arrows", false));
        root.add("skeleton_arrow_pickup@limit", arrows);
        return root.toString().getBytes(StandardCharsets.UTF_8);
    }
}
