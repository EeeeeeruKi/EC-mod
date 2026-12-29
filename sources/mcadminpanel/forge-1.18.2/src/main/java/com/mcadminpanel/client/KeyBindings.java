package com.mcadminpanel.client;

import net.minecraft.client.Minecraft;
import net.minecraftforge.client.ClientRegistry;

public final class KeyBindings {
    private KeyBindings() {
    }

    public static void register() {
        for (ShortcutRegistry.Shortcut s : ShortcutRegistry.all()) {
            ClientRegistry.registerKeyBinding(s.key());
        }
    }

    public static void onClientTick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        for (ShortcutRegistry.Shortcut s : ShortcutRegistry.all()) {
            boolean pressed = false;
            while (s.key().consumeClick()) pressed = true;
            // only react in-game; inside the panel the screen handles keys itself
            if (pressed && mc.screen == null) s.run();
        }
    }
}
