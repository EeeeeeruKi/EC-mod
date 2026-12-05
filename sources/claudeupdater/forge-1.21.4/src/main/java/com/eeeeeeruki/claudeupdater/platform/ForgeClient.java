package com.eeeeeeruki.claudeupdater.platform;

import com.eeeeeeruki.claudeupdater.client.ClientHooks;
import com.eeeeeeruki.claudeupdater.client.Keys;
import com.eeeeeeruki.claudeupdater.client.UpdateIconButton;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.ConfigScreenHandler;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

/** Client-only registration, in its own class so a server never loads screen classes. */
public final class ForgeClient {
    private ForgeClient() {
    }

    static void init(IEventBus modBus, FMLJavaModLoadingContext context) {
        // the keys (shown in Controls)
        modBus.addListener(ForgeClient::onKeys);

        // the buttons on the title screen and the pause menu, and the client tick (shortcut key, startup screen)
        MinecraftForge.EVENT_BUS.addListener(ForgeClient::onInit);
        MinecraftForge.EVENT_BUS.addListener(ForgeClient::onTick);

        // the mod list's config button opens the update check
        context.registerExtensionPoint(ConfigScreenHandler.ConfigScreenFactory.class,
                () -> new ConfigScreenHandler.ConfigScreenFactory((mc, parent) -> ClientHooks.openMenu(parent)));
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

    private static void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.END) ClientHooks.onClientTick();
    }
}
