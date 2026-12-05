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

/** Client-only registration, in its own class so a server never loads screen classes. */
public final class ForgeClient {
    private ForgeClient() {
    }

    static void init(IEventBus modBus) {
        // the keys (shown in Controls)
        modBus.addListener((net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent e) -> e.enqueueWork(() -> {
            net.minecraftforge.client.ClientRegistry.registerKeyBinding(Keys.UPDATE);
            net.minecraftforge.client.ClientRegistry.registerKeyBinding(Keys.SECRET);
        }));

        // the buttons on the title screen and the pause menu, and the client tick (shortcut key, startup screen)
        MinecraftForge.EVENT_BUS.addListener(ForgeClient::onInit);
        MinecraftForge.EVENT_BUS.addListener(ForgeClient::onTick);

        // the mod list's config button opens the update check
        ModLoadingContext.get().registerExtensionPoint(net.minecraftforge.client.ConfigGuiHandler.ConfigGuiFactory.class,
                () -> new net.minecraftforge.client.ConfigGuiHandler.ConfigGuiFactory((mc, parent) -> ClientHooks.openMenu(parent)));
    }


    private static void onInit(ScreenEvent.InitScreenEvent.Post event) {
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
