package com.eeeeeeruki.claudeupdater.client;

import com.eeeeeeruki.claudeupdater.core.UpdateCandidate;
import com.eeeeeeruki.claudeupdater.core.UpdaterCore;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;

import java.util.List;

/** Client glue shared by every loader: the shortcut keys and showing the update screen after startup. */
public final class ClientHooks {
    private ClientHooks() {
    }

    private static boolean shown;

    /** Called every client tick by the loader entry point (also on the title screen and other menus). */
    public static void onClientTick() {
        Minecraft mc = Minecraft.getInstance();
        Screen screen = mc.gui.screen();
        if (Keys.updatePressed()) onShortcut(mc, screen);

        if (shown || !UpdaterCore.checked()) return;
        if (!(screen instanceof TitleScreen)) return;
        shown = true;
        List<UpdateCandidate> found = UpdaterCore.found();
        if (!found.isEmpty()) mc.gui.setScreen(new UpdateScreen(screen, found));
    }

    /**
     * The update shortcut (Ctrl+U by default): opens the update check over the current menu or the world, or
     * the install screen when the ??? key is held too. Works even when another mod hides the title-screen button.
     */
    private static void onShortcut(Minecraft mc, Screen screen) {
        if (screen == null) {
            if (mc.level != null) mc.gui.setScreen(openMenu(null)); // while playing
            return;
        }
        if (screen instanceof BaseScreen) return; // already in one of ours
        if (screen.getFocused() instanceof EditBox) return; // typing in a text field
        mc.gui.setScreen(openMenu(screen));
    }

    /** The update menu, or the install screen when the ??? key is held. Also used by the mod list's config button. */
    public static Screen openMenu(Screen parent) {
        boolean secret;
        try {
            secret = Keys.secretHeld();
        } catch (Throwable t) {
            secret = false;
        }
        return secret ? new InstallScreen(parent) : new UpdateScreen(parent);
    }

    /** Where the update check can be opened from, for the texts on the screens. */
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
