package com.eeeeeeruki.minecrafttweak.client.feature;

import net.minecraft.client.settings.KeyBinding;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

/** キーが実際に押されているか（1.12.2 版。画面を開いている間も分かる）。 */
final class HeldKeys {
    private HeldKeys() {
    }

    static boolean held(KeyBinding key) {
        int code = key.getKeyCode();
        if (code == Keyboard.KEY_NONE) {
            return false;
        }
        return code < 0 ? code + 100 >= 0 && Mouse.isButtonDown(code + 100) : code < Keyboard.KEYBOARD_SIZE && Keyboard.isKeyDown(code);
    }

    static float axis(boolean plus, boolean minus) {
        return plus == minus ? 0.0F : plus ? 1.0F : -1.0F;
    }
}
