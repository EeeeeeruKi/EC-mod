package com.mcadminpanel.client;

import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;

public final class KeyBindings {
    private KeyBindings() {
    }

    public static void register(RegisterKeyMappingsEvent event) {
        for (ShortcutRegistry.Shortcut s : ShortcutRegistry.all()) {
            event.register(s.key());
        }
    }

    public static void onClientTick(ClientTickEvent.Post event) {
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
