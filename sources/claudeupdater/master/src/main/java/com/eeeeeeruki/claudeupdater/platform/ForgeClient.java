//#file-if FORGELIKE or NEO21
package com.eeeeeeruki.claudeupdater.platform;

import com.eeeeeeruki.claudeupdater.client.ClientHooks;
import com.eeeeeeruki.claudeupdater.client.Keys;
import com.eeeeeeruki.claudeupdater.client.UpdateIconButton;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
//#if NEO21
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;
//#else
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;
//#endif
//#if FORGELIKE and MC>=11900
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.ConfigScreenHandler;
//#endif
//#if FORGE and MC>=12100
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
//#endif

/** Client-only registration, in its own class so a server never loads screen classes. */
public final class ForgeClient {
    private ForgeClient() {
    }

//#if NEO21
    static void init(IEventBus modBus, ModContainer container) {
//#elif FORGE and MC>=12100
    static void init(IEventBus modBus, FMLJavaModLoadingContext context) {
//#else
    static void init(IEventBus modBus) {
//#endif
        // the keys (shown in Controls)
//#if NEO21 or MC>=11900
        modBus.addListener(ForgeClient::onKeys);
//#elif MC>=11800
        modBus.addListener((net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent e) -> e.enqueueWork(() -> {
            net.minecraftforge.client.ClientRegistry.registerKeyBinding(Keys.UPDATE);
            net.minecraftforge.client.ClientRegistry.registerKeyBinding(Keys.SECRET);
        }));
//#else
        modBus.addListener((net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent e) -> e.enqueueWork(() -> {
            net.minecraftforge.fml.client.registry.ClientRegistry.registerKeyBinding(Keys.UPDATE);
            net.minecraftforge.fml.client.registry.ClientRegistry.registerKeyBinding(Keys.SECRET);
        }));
//#endif

        // the buttons on the title screen and the pause menu, and the client tick (shortcut key, startup screen)
//#if NEO21
        NeoForge.EVENT_BUS.addListener(ForgeClient::onInit);
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> ClientHooks.onClientTick());
//#elif FEB7
        MinecraftForge.EVENT_BUS.addListener(ForgeClient::onInit);
        TickEvent.ClientTickEvent.Post.BUS.addListener(e -> ClientHooks.onClientTick());
//#else
        MinecraftForge.EVENT_BUS.addListener(ForgeClient::onInit);
        MinecraftForge.EVENT_BUS.addListener(ForgeClient::onTick);
//#endif

        // the mod list's config button opens the update check
//#if NEO21
        container.registerExtensionPoint(IConfigScreenFactory.class,
                (IConfigScreenFactory) (mod, parent) -> ClientHooks.openMenu(parent));
//#elif FORGE and MC>=12100
        context.registerExtensionPoint(ConfigScreenHandler.ConfigScreenFactory.class,
                () -> new ConfigScreenHandler.ConfigScreenFactory((mc, parent) -> ClientHooks.openMenu(parent)));
//#elif MC>=11900
        ModLoadingContext.get().registerExtensionPoint(ConfigScreenHandler.ConfigScreenFactory.class,
                () -> new ConfigScreenHandler.ConfigScreenFactory((mc, parent) -> ClientHooks.openMenu(parent)));
//#elif MC>=11700
        ModLoadingContext.get().registerExtensionPoint(net.minecraftforge.client.ConfigGuiHandler.ConfigGuiFactory.class,
                () -> new net.minecraftforge.client.ConfigGuiHandler.ConfigGuiFactory((mc, parent) -> ClientHooks.openMenu(parent)));
//#else
        ModLoadingContext.get().registerExtensionPoint(net.minecraftforge.fml.ExtensionPoint.CONFIGGUIFACTORY,
                () -> (mc, parent) -> ClientHooks.openMenu(parent));
//#endif
    }

//#if NEO21 or MC>=11900
    private static void onKeys(RegisterKeyMappingsEvent event) {
        event.register(Keys.UPDATE);
        event.register(Keys.SECRET);
    }
//#endif

    private static void onInit(ScreenEvent.Init.Post event) {
        Screen screen = event.getScreen();
        if (screen instanceof TitleScreen) {
            UpdateIconButton.addTo(screen, w -> event.addListener(w));
        } else if (screen instanceof PauseScreen) {
            UpdateIconButton.addToPause(screen, w -> event.addListener(w));
        }
    }

//#if not NEO21 and not FEB7
    private static void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.END) ClientHooks.onClientTick();
    }
//#endif
}
