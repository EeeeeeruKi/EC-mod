//#file-if FABRIC
package com.eeeeeeruki.claudeupdater.platform;

import com.eeeeeeruki.claudeupdater.client.ClientHooks;
import com.eeeeeeruki.claudeupdater.client.Keys;
import com.eeeeeeruki.claudeupdater.client.UpdateIconButton;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.TitleScreen;

/** Fabric client entry point: keys, the title-screen and pause-menu buttons, and the update screen. */
public class FabricClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        Keys.registerFabric();
        ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
            if (screen instanceof TitleScreen) {
                UpdateIconButton.addTo(screen, b -> Screens.getButtons(screen).add(b));
            } else if (screen instanceof PauseScreen) {
                UpdateIconButton.addToPause(screen, b -> Screens.getButtons(screen).add(b));
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(mc -> ClientHooks.onClientTick());
    }
}
