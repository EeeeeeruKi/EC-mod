package com.eeeeeeruki.claudeupdater.platform;

import com.eeeeeeruki.claudeupdater.client.ClientHooks;
import com.eeeeeeruki.claudeupdater.client.Keys;
import com.eeeeeeruki.claudeupdater.client.UpdateIconButton;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;

/** Client-only registration, in its own class so a server never loads screen classes. */
public final class ForgeClient {
    private ForgeClient() {
    }

    static void init(IEventBus modBus, ModContainer container) {
        // the keys (shown in Controls)
        modBus.addListener(ForgeClient::onKeys);

        // the buttons on the title screen and the pause menu, and the client tick (shortcut key, startup screen)
        NeoForge.EVENT_BUS.addListener(ForgeClient::onInit);
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> ClientHooks.onClientTick());

        // the mod list's config button opens the update check
        container.registerExtensionPoint(IConfigScreenFactory.class,
                (IConfigScreenFactory) (mod, parent) -> ClientHooks.openMenu(parent));
    }

    private static void onKeys(RegisterKeyMappingsEvent event) {
        event.register(Keys.UPDATE);
        event.register(Keys.SECRET);
    }

    private static void onInit(ScreenEvent.Init.Post event) {
        Screen screen = event.getScreen();
        if (screen instanceof TitleScreen) {
            UpdateIconButton.addTo(screen, w -> event.addListener(w));
        } else if (screen instanceof PauseScreen) {
            UpdateIconButton.addToPause(screen, w -> event.addListener(w));
        }
    }

}
