package com.eeeeeeruki.minecrafttweak.paper;

import com.google.gson.JsonObject;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

import java.nio.charset.StandardCharsets;

/** config.yml の読み書きと、twEEk（mod 版）へ送る「ホストの設定」。 */
final class Settings {
    /** twEEk で「サーバーの設定に合わせる」機能（mod 版の hostControlled と同じ） */
    private static final String[] HOST_CONTROLLED = {"xp_pickup", "custom_cooldown", "custom_spawn", "longer_chat", "dice_bot", "chat_extras",
            "dying_mob_no_hitbox", "skeleton_arrow_pickup", "section_codes", "command_level"};
    /** サーバーが禁止できる機能（mod 版の bannable と同じ）と、上限を決められる設定・その最大。 */
    private static final String[][] LIMITS = {{"streamer_mode"}, {"compact_toasts"}, {"inventory_peek"}, {"bright_gamma", "gamma", "1500"}, {"freecam", "distance", "256", "speed", "60"}};

    /** 「チャットの追加機能」の中で、前は「チャットの画像」「チャットのファイル添付」だった設定。 */
    private static final String[] IMAGE_OPTIONS = {"max_height", "max_upload_kb", "load_links"};
    private static final String[] FILE_OPTIONS = {"max_file_kb"};
    private static final String[] EXTRA_OPTIONS = {"menu", "select", "links", "commands", "markdown"};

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

    /** 画像を中継するか。 */
    boolean images() {
        return on("chat_extras") && bool("chat_extras", "images", true);
    }

    /** ファイルを中継するか。 */
    boolean files() {
        return on("chat_extras") && bool("chat_extras", "files", true);
    }

    /** 右クリックのメニューからの削除を受け付けるか。 */
    boolean menu() {
        return on("chat_extras") && bool("chat_extras", "menu", true);
    }

    /**
     * 前の版の config.yml（画像・ファイル・追加機能が別々）を、新しい形に書きかえる。書きかえたら true。
     */
    static boolean migrate(FileConfiguration config) {
        boolean hasImages = config.contains("features.chat_images", true);
        boolean hasFiles = config.contains("features.chat_files", true);
        if (!hasImages && !hasFiles) {
            return false;
        }
        String merged = "features.chat_extras.";
        boolean images = hasImages && config.getBoolean("features.chat_images.enabled", false);
        boolean files = hasFiles && config.getBoolean("features.chat_files.enabled", false);
        boolean extras = config.contains(merged + "enabled", true) && config.getBoolean(merged + "enabled", false);
        move(config, "features.chat_images.", merged, IMAGE_OPTIONS);
        move(config, "features.chat_files.", merged, FILE_OPTIONS);
        config.set("features.chat_images", null);
        config.set("features.chat_files", null);
        boolean any = images || files || extras;
        config.set(merged + "enabled", any);
        // 全部オフだった時は、中の設定は初期値（全部オン）のまま
        config.set(merged + "images", !any || images);
        config.set(merged + "files", !any || files);
        if (any && !extras) {
            for (String key : EXTRA_OPTIONS) {
                config.set(merged + key, false);
            }
        }
        config.setComments("features.chat_extras", java.util.List.of(
                "チャットの追加機能（前の「チャットの画像」「チャットのファイル添付」もここにまとめました）",
                "images: 画像の中継 / files: ファイルの中継（plugins/<このプラグイン>/files に置いて中継します。止めると消えます）",
                "max_file_kb: 送れるファイルの大きさの上限（KB。64〜4194304。2GBなら2097152）"));
        return true;
    }

    private static void move(FileConfiguration config, String from, String to, String[] keys) {
        for (String key : keys) {
            if (config.contains(from + key, true)) {
                config.set(to + key, config.get(from + key));
            }
        }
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
        // 古い版の twEEk にも合うように、画像とファイルは前の名前でも知らせる（mod 版の ChatMerge と同じ）
        JsonObject merged = root.getAsJsonObject("chat_extras");
        if (merged != null) {
            boolean extras = false;
            for (String key : EXTRA_OPTIONS) {
                extras |= bool("chat_extras", key, true);
            }
            merged.addProperty("on", on("chat_extras") && extras);
            JsonObject opts = merged.getAsJsonObject("o");
            root.add("chat_images", old(images(), opts, IMAGE_OPTIONS));
            root.add("chat_files", old(files(), opts, FILE_OPTIONS));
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

    private static JsonObject old(boolean on, JsonObject options, String[] names) {
        JsonObject o = new JsonObject();
        o.addProperty("on", on);
        JsonObject values = new JsonObject();
        for (String name : names) {
            if (options.has(name)) {
                values.add(name, options.get(name));
            }
        }
        o.add("o", values);
        return o;
    }
}
