package com.eeeeeeruki.claudeupdater.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;

import java.util.Locale;

/**
 * The two key mappings (they show up in Controls and can be changed there), and reading them straight from the
 * keyboard. The keys are read every client tick instead of through key events: that works the same way on
 * the title screen, on any other menu and while playing, on every loader and version.
 */
public final class Keys {
    private Keys() {
    }

    // key codes: GLFW keys up to 26.2, SDL scancodes from 26.3 (Minecraft moved from GLFW to SDL)
    private static final InputConstants.Type KEYBOARD = InputConstants.Type.KEYBOARD;
    private static final int K_U = InputConstants.KEY_U;
    private static final int K_LSHIFT = InputConstants.KEY_LSHIFT, K_RSHIFT = InputConstants.KEY_RSHIFT;
    private static final int K_LCTRL = InputConstants.KEY_LCONTROL, K_RCTRL = InputConstants.KEY_RCONTROL;
    private static final int K_LALT = InputConstants.KEY_LALT, K_RALT = InputConstants.KEY_RALT;
    private static final int K_LSUPER = InputConstants.KEY_LGUI, K_RSUPER = InputConstants.KEY_RGUI;

    private static final KeyMapping.Category CATEGORY = KeyMapping.Category.MISC;

    /** Ctrl + this key (U by default) opens the update check, from any menu or while playing. */
    public static final KeyMapping UPDATE = new KeyMapping("MODの更新を確認", KEYBOARD, K_U, CATEGORY);
    /**
     * Hold this together with Ctrl while opening the update menu to get the install screen. Shown as ??? in
     * Controls. Right Shift by default so it does not take Left Shift away from sneaking; either Shift works.
     */
    public static final KeyMapping SECRET = new KeyMapping("???", KEYBOARD, K_RSHIFT, CATEGORY);

    /** Fabric: adds the keys to Controls (called from the client entry point). */
    public static void registerFabric() {
        KeyMappingHelper.registerKeyMapping(UPDATE);
        KeyMappingHelper.registerKeyMapping(SECRET);
    }

    private static boolean updateWasDown;

    /** True once per press of the update shortcut (with its modifier). */
    public static boolean updatePressed() {
        boolean down = isDown(UPDATE);
        boolean pressed = down && !updateWasDown;
        updateWasDown = down;
        return pressed;
    }

    /** True while the ??? key (and its modifier) is held. */
    public static boolean secretHeld() {
        return isDown(SECRET);
    }

    private static boolean isDown(KeyMapping k) {
        InputConstants.Key key = boundKey(k);
        if (key == null || key.equals(InputConstants.UNKNOWN)) return false;
        int code = key.getValue();
        boolean down;
        if (key.getType() == KEYBOARD) {
            down = keyDown(code);
            // either Shift / Ctrl / Alt counts, whichever side was bound
            if (code == K_LSHIFT || code == K_RSHIFT) down = shift();
            if (code == K_LCTRL || code == K_RCTRL) down = ctrl();
            if (code == K_LALT || code == K_RALT) down = alt();
        } else if (key.getType() == InputConstants.Type.MOUSE) {
            down = mouseDown(code);
        } else {
            down = false;
        }
        return down && modifierDown(k);
    }

    private static InputConstants.Key boundKey(KeyMapping k) {
        return KeyMappingHelper.getBoundKeyOf(k);
    }

    private static boolean modifierDown(KeyMapping k) {
        return ctrl(); // no key modifiers here (Fabric, Forge 1.21.9+): both keys are used together with Ctrl
    }

    private static boolean keyDown(int code) {
        if (code <= 0) return false;
        return InputConstants.isKeyDown(code);
    }

    private static boolean mouseDown(int button) {
        return false; // SDL: mouse buttons are not polled here (bind the shortcut to a key)
    }

    private static final boolean MAC = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("mac");

    /** Ctrl (Command on a Mac, like the game's own shortcuts). */
    static boolean ctrl() {
        if (MAC) return keyDown(K_LSUPER) || keyDown(K_RSUPER);
        return keyDown(K_LCTRL) || keyDown(K_RCTRL);
    }

    static boolean shift() {
        return keyDown(K_LSHIFT) || keyDown(K_RSHIFT);
    }

    static boolean alt() {
        return keyDown(K_LALT) || keyDown(K_RALT);
    }

    /** How the shortcut is shown in texts, e.g. "Ctrl+U". */
    public static String updateName() {
        String key = UPDATE.getTranslatedKeyMessage().getString();
        return (MAC ? "Cmd+" : "Ctrl+") + key;
    }
}
