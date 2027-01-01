//#file-if not LEGACY
package com.eeeeeeruki.minecrafttweak.client.feature;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
//#if MC<260300
import org.lwjgl.glfw.GLFW;
//#endif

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
//#if MC>=260400
            // 26.4 からは SDL の状態を見る（ボタンの番号は 左=1・中=2・右=3）
            return (org.lwjgl.sdl.SDLMouse.SDL_GetMouseState((java.nio.FloatBuffer) null, (java.nio.FloatBuffer) null)
                    & (1 << (code - 1))) != 0;
//#elif MC>=260300
            return code == InputConstants.MOUSE_BUTTON_LEFT ? mc.mouseHandler.isLeftPressed()
                    : code == InputConstants.MOUSE_BUTTON_RIGHT ? mc.mouseHandler.isRightPressed()
                    : code == InputConstants.MOUSE_BUTTON_MIDDLE && mc.mouseHandler.isMiddlePressed();
//#elif MC>=12109
            return GLFW.glfwGetMouseButton(mc.getWindow().handle(), code) == GLFW.GLFW_PRESS;
//#else
            return GLFW.glfwGetMouseButton(mc.getWindow().getWindow(), code) == GLFW.GLFW_PRESS;
//#endif
        }
//#if MC<260300
        if (key.getType() == InputConstants.Type.SCANCODE) {
            return false;
        }
//#endif
        if (code == InputConstants.UNKNOWN.getValue()) {
            return false;
        }
//#if MC>=260300
        return InputConstants.isKeyDown(code);
//#elif MC>=12109
        return InputConstants.isKeyDown(mc.getWindow(), code);
//#else
        return InputConstants.isKeyDown(mc.getWindow().getWindow(), code);
//#endif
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
