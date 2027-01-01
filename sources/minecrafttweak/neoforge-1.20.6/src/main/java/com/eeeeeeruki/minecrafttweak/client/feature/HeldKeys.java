package com.eeeeeeruki.minecrafttweak.client.feature;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import org.lwjgl.glfw.GLFW;

/**
 * キーが実際に押されているかと、KeyMapping.isDown() の答えの差しかえ（mixin/peek/KeyDownMixin から呼ぶ）。
 * 画面が開くとゲームはキーを「離した」ことにするので、インベントリを開いたままの移動では、キーボードの状態を直接見る。
 * ここで答えるので、移動の処理がどんな形の版でも同じように動く。
 */
public final class HeldKeys {
    private HeldKeys() {
    }

    /** キーが実際に押されているか（番号のない特別なキーは調べられないので false）。 */
    public static boolean held(KeyMapping mapping) {
        Minecraft mc = Minecraft.getInstance();
        InputConstants.Key key = InputConstants.getKey(mapping.saveString());
        int code = key.getValue();
        if (key.getType() == InputConstants.Type.MOUSE) {
            return GLFW.glfwGetMouseButton(mc.getWindow().getWindow(), code) == GLFW.GLFW_PRESS;
        }
        if (key.getType() == InputConstants.Type.SCANCODE) {
            return false;
        }
        if (code == InputConstants.UNKNOWN.getValue()) {
            return false;
        }
        return InputConstants.isKeyDown(mc.getWindow().getWindow(), code);
    }

    /** isDown() の答えを差しかえるなら true / false、ふつうのままなら null。 */
    public static Boolean override(KeyMapping mapping) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.options == null || mc.player == null) {
            return null;
        }
        Options o = mc.options;
        if (mapping == o.keyPlayerList) {
            return InventoryPeek.listHeld(mapping) ? Boolean.TRUE : null;
        }
        boolean move = mapping == o.keyUp || mapping == o.keyDown || mapping == o.keyLeft || mapping == o.keyRight
                || mapping == o.keyJump || mapping == o.keySprint;
        if (!move && mapping != o.keyShift) {
            return null;
        }
        if (Freecam.active()) {
            return Boolean.FALSE; // 動かすのはカメラだけで、体は止めておく
        }
        if (mc.screen == null || !InventoryPeek.moving()) {
            return null;
        }
        return move ? held(mapping) : InventoryPeek.keepsSneaking();
    }
}
