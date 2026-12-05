package com.eeeeeeruki.claudeupdater.client;

import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.settings.KeyBinding;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.client.settings.KeyModifier;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

/** 1.12.2: the two key bindings, read straight from the keyboard every client tick. */
public final class Keys {
    private Keys() {
    }

    public static final KeyBinding UPDATE = new KeyBinding("MODの更新を確認", KeyConflictContext.UNIVERSAL, KeyModifier.CONTROL,
            Keyboard.KEY_U, "key.categories.misc");
    public static final KeyBinding SECRET = new KeyBinding("???", KeyConflictContext.GUI, KeyModifier.CONTROL,
            Keyboard.KEY_LSHIFT, "key.categories.misc");

    private static boolean updateWasDown;

    public static boolean updatePressed() {
        boolean down = isDown(UPDATE);
        boolean pressed = down && !updateWasDown;
        updateWasDown = down;
        return pressed;
    }

    public static boolean secretHeld() {
        return isDown(SECRET);
    }

    private static boolean isDown(KeyBinding k) {
        int code = k.getKeyCode();
        if (code == Keyboard.KEY_NONE) return false;
        boolean down;
        if (code < 0) {
            down = Mouse.isButtonDown(code + 100);
        } else if (code == Keyboard.KEY_LSHIFT || code == Keyboard.KEY_RSHIFT) {
            down = GuiScreen.isShiftKeyDown();
        } else if (code == Keyboard.KEY_LCONTROL || code == Keyboard.KEY_RCONTROL) {
            down = GuiScreen.isCtrlKeyDown();
        } else if (code == Keyboard.KEY_LMENU || code == Keyboard.KEY_RMENU) {
            down = GuiScreen.isAltKeyDown();
        } else {
            down = Keyboard.isKeyDown(code);
        }
        KeyModifier m = k.getKeyModifier();
        if (m == KeyModifier.CONTROL) down &= GuiScreen.isCtrlKeyDown();
        else if (m == KeyModifier.SHIFT) down &= GuiScreen.isShiftKeyDown();
        else if (m == KeyModifier.ALT) down &= GuiScreen.isAltKeyDown();
        return down;
    }

    public static String updateName() {
        return UPDATE.getDisplayName(); // Forge writes the modifier in front ("CTRL + U")
    }
}
