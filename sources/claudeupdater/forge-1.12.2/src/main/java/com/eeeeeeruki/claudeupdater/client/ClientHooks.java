package com.eeeeeeruki.claudeupdater.client;

import com.eeeeeeruki.claudeupdater.core.UpdateCandidate;
import com.eeeeeeruki.claudeupdater.core.UpdaterCore;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiChat;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.client.gui.GuiRepair;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiScreenBook;
import net.minecraft.client.gui.inventory.GuiContainerCreative;
import net.minecraft.client.gui.inventory.GuiEditSign;

import java.util.List;

/** 1.12.2 client glue: the shortcut keys and showing the update screen after startup. */
public final class ClientHooks {
    private ClientHooks() {
    }

    private static boolean shown;

    public static void onClientTick() {
        Minecraft mc = Minecraft.getMinecraft();
        GuiScreen screen = mc.currentScreen;
        if (Keys.updatePressed()) onShortcut(mc, screen);

        if (shown || !UpdaterCore.checked()) return;
        if (!(screen instanceof GuiMainMenu)) return;
        shown = true;
        List<UpdateCandidate> found = UpdaterCore.found();
        if (!found.isEmpty()) mc.displayGuiScreen(new UpdateScreen(screen, found));
    }

    private static void onShortcut(Minecraft mc, GuiScreen screen) {
        if (screen == null) {
            if (mc.world != null) mc.displayGuiScreen(openMenu(null));
            return;
        }
        if (screen instanceof BaseScreen) return;
        // screens where Ctrl+U could be typed into a text field
        if (screen instanceof GuiChat || screen instanceof GuiEditSign || screen instanceof GuiScreenBook
                || screen instanceof GuiRepair || screen instanceof GuiContainerCreative) return;
        mc.displayGuiScreen(openMenu(screen));
    }

    public static GuiScreen openMenu(GuiScreen parent) {
        boolean secret;
        try {
            secret = Keys.secretHeld();
        } catch (Throwable t) {
            secret = false;
        }
        return secret ? new InstallScreen(parent) : new UpdateScreen(parent);
    }

    public static String shortcutHint() {
        String key;
        try {
            key = Keys.updateName();
        } catch (Throwable t) {
            key = "Ctrl+U";
        }
        return key + "（ワールドの中でも使えます）を押すか、タイトル画面・ポーズ画面の更新ボタン（矢印のアイコン）";
    }
}
