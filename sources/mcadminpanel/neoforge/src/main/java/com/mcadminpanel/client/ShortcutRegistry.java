package com.mcadminpanel.client;

import com.mcadminpanel.client.screen.AdminPanelScreen;
import com.mcadminpanel.config.ClientConfig;
import com.mcadminpanel.network.C2SPayloads;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * Every shortcut is defined once here and used by both the GUI (quick bar, shortcuts tab) and the keyboard.
 */
public final class ShortcutRegistry {
    public static final String KEY_CATEGORY = "key.categories.mcadminpanel";

    /**
     * @param needsPanelPermission if true, running it requires the panel permission level
     */
    public record Shortcut(String id, Supplier<Component> label, Runnable action, KeyMapping key,
                           boolean needsPanelPermission) {
        public void run() {
            if (needsPanelPermission && !ClientState.canUsePanel()) {
                ClientState.setStatus(Component.translatable("mcadminpanel.error.no_permission"), false);
                return;
            }
            action.run();
        }
    }

    private static final Map<String, Shortcut> SHORTCUTS = new LinkedHashMap<>();

    private ShortcutRegistry() {
    }

    private static KeyMapping key(String id, int defaultKey) {
        return new KeyMapping("key.mcadminpanel." + id, KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM,
                defaultKey, KEY_CATEGORY);
    }

    private static void add(String id, Runnable action) {
        add(id, GLFW.GLFW_KEY_UNKNOWN, action);
    }

    private static void add(String id, int defaultKey, Runnable action) {
        SHORTCUTS.put(id, new Shortcut(id, () -> Component.translatable("mcadminpanel.shortcut." + id), action,
                key(id, defaultKey), true));
    }

    private static void command(String id, String command) {
        add(id, () -> CommandRunner.run(command));
    }

    /** Runs a player action on ourselves, or falls back to a vanilla command if the server lacks the mod. */
    private static void selfAction(String action, String fallbackCommand) {
        var player = Minecraft.getInstance().player;
        if (player == null) return;
        if (ClientState.serverHasMod()) {
            ClientState.send(new C2SPayloads.PlayerAction(player.getUUID(), action, ""));
        } else {
            CommandRunner.run(fallbackCommand);
        }
    }

    private static void toggleRule(String rule) {
        if (ClientState.serverHasMod()) {
            ClientState.send(new C2SPayloads.SetGameRule(rule, "toggle"));
        } else {
            ClientState.setStatus(Component.translatable("mcadminpanel.error.server_missing_mod"), false);
        }
    }

    static {
        add("open_panel", GLFW.GLFW_KEY_F7, () -> AdminPanelScreen.open(null));
        for (AdminPanelScreen.Tab tab : AdminPanelScreen.Tab.values()) {
            add("tab_" + tab.id(), () -> AdminPanelScreen.open(tab));
        }
        command("gm_survival", "gamemode survival");
        command("gm_creative", "gamemode creative");
        command("gm_adventure", "gamemode adventure");
        command("gm_spectator", "gamemode spectator");
        add("heal_self", () -> selfAction("heal", "effect give @s minecraft:instant_health 1 10 true"));
        add("feed_self", () -> selfAction("feed", "effect give @s minecraft:saturation 1 20 true"));
        command("time_day", "time set day");
        command("time_night", "time set night");
        command("weather_clear", "weather clear");
        command("weather_rain", "weather rain");
        add("toggle_daylight", () -> toggleRule("doDaylightCycle"));
        add("toggle_weather_cycle", () -> toggleRule("doWeatherCycle"));
        add("toggle_mob_spawning", () -> toggleRule("doMobSpawning"));
        add("toggle_keep_inventory", () -> toggleRule("keepInventory"));

        for (int i = 0; i < ClientConfig.CUSTOM_SLOT_COUNT; i++) {
            final int slot = i;
            String id = "custom_" + (i + 1);
            SHORTCUTS.put(id, new Shortcut(id, () -> customLabel(slot), () -> {
                String cmd = CommandRunner.customSlot(slot);
                if (cmd.isBlank()) {
                    ClientState.setStatus(Component.translatable("mcadminpanel.shortcut.custom_empty", slot + 1), false);
                } else {
                    CommandRunner.run(cmd);
                }
            }, key(id, GLFW.GLFW_KEY_UNKNOWN), true));
        }
    }

    private static Component customLabel(int slot) {
        String cmd = CommandRunner.customSlot(slot);
        return cmd.isBlank()
                ? Component.translatable("mcadminpanel.shortcut.custom", slot + 1)
                : Component.translatable("mcadminpanel.shortcut.custom_with", slot + 1, "/" + cmd);
    }

    public static List<Shortcut> all() {
        return Collections.unmodifiableList(new ArrayList<>(SHORTCUTS.values()));
    }

    @Nullable
    public static Shortcut get(String id) {
        return SHORTCUTS.get(id);
    }

    public static Shortcut openPanel() {
        return SHORTCUTS.get("open_panel");
    }
}
