package com.eeeeeeruki.claudeupdater.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiIngameMenu;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraftforge.client.event.GuiScreenEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.client.config.GuiUtils;
import net.minecraftforge.fml.client.registry.ClientRegistry;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.util.ArrayList;
import java.util.List;

/** 1.12.2 client registration: keys, the buttons on the title screen and pause menu, and the client tick. */
public final class LegacyClient {
    private LegacyClient() {
    }

    /** The icon buttons added to the screen that is open now (for their tooltips). */
    private static final List<UpdateIconButton> added = new ArrayList<>();

    public static void init() {
        ClientRegistry.registerKeyBinding(Keys.UPDATE);
        ClientRegistry.registerKeyBinding(Keys.SECRET);
        MinecraftForge.EVENT_BUS.register(new LegacyClient.Events());
    }

    public static final class Events {
        @SubscribeEvent
        public void onInit(GuiScreenEvent.InitGuiEvent.Post event) {
            added.clear();
            List<GuiButton> buttons = event.getButtonList();
            int before = buttons.size();
            if (event.getGui() instanceof GuiMainMenu) {
                UpdateIconButton.addTo(event.getGui(), buttons);
            } else if (event.getGui() instanceof GuiIngameMenu) {
                UpdateIconButton.addToPause(event.getGui(), buttons);
            }
            for (int i = before; i < buttons.size(); i++) {
                if (buttons.get(i) instanceof UpdateIconButton) added.add((UpdateIconButton) buttons.get(i));
            }
        }

        @SubscribeEvent
        public void onAction(GuiScreenEvent.ActionPerformedEvent.Pre event) {
            if (event.getButton() instanceof UpdateIconButton) {
                event.getButton().playPressSound(Minecraft.getMinecraft().getSoundHandler());
                ((UpdateIconButton) event.getButton()).press();
                event.setCanceled(true);
            }
        }

        @SubscribeEvent
        public void onDraw(GuiScreenEvent.DrawScreenEvent.Post event) {
            if (!(event.getGui() instanceof GuiMainMenu) && !(event.getGui() instanceof GuiIngameMenu)) return;
            for (UpdateIconButton b : added) {
                if (b.isOver(event.getMouseX(), event.getMouseY())) {
                    Minecraft mc = Minecraft.getMinecraft();
                    GuiUtils.drawHoveringText(java.util.Collections.singletonList(b.tooltip), event.getMouseX(), event.getMouseY(),
                            event.getGui().width, event.getGui().height, 200, mc.fontRenderer);
                    GlStateManager.disableLighting();
                    return;
                }
            }
        }

        @SubscribeEvent
        public void onTick(TickEvent.ClientTickEvent event) {
            if (event.phase == TickEvent.Phase.END) ClientHooks.onClientTick();
        }
    }
}
