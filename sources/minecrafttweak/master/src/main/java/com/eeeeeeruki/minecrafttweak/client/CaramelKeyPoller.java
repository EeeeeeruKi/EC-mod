//#file-if CARAMEL_NEO
package com.eeeeeeruki.minecrafttweak.client;

import com.eeeeeeruki.minecrafttweak.feature.fixes.CaramelChatFixFeature;
import com.sun.jna.Library;
import com.sun.jna.Native;
import com.sun.jna.NativeLong;
import com.sun.jna.Pointer;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWNativeX11;

/**
 * caramelChat の修正（入力）: IBus などで caramelChat の入力欄を使っていると、BackSpace・Esc・Enter などのキーが
 * Minecraft に届かないことがある（日本語入力のソフトがキーを受け取ったまま返さない）。
 * そのときは、キーボードの今の状態（X11 の XQueryKeymap）を毎フレーム見て、押されたのに Minecraft に届いていないキーを
 * 代わりに Minecraft に渡す。日本語の変換中は渡さない（変換中のキーは日本語入力のもの）。
 */
public final class CaramelKeyPoller {
    private CaramelKeyPoller() {
    }

    public interface X11 extends Library {
        int XQueryKeymap(Pointer display, byte[] keys);

        byte XKeysymToKeycode(Pointer display, NativeLong keysym);
    }

    /** GLFW のキー番号と X11 の keysym（BackSpace, Esc, Enter, テンキーEnter, Tab, Delete, ←, →, ↑, ↓, Home, End） */
    private static final int[] GLFW_KEYS = {259, 256, 257, 335, 258, 261, 263, 262, 265, 264, 268, 269};
    private static final long[] KEYSYMS = {0xff08, 0xff1b, 0xff0d, 0xff8d, 0xff09, 0xffff, 0xff51, 0xff53, 0xff52, 0xff54, 0xff50, 0xff57};
    private static final long REPEAT_DELAY = 500_000_000L, REPEAT_EVERY = 50_000_000L;

    private static X11 x11;
    private static boolean failed;
    private static int[] keycodes;
    private static final boolean[] down = new boolean[GLFW_KEYS.length];
    private static final long[] downAt = new long[GLFW_KEYS.length];
    private static final long[] lastRepeat = new long[GLFW_KEYS.length];
    private static final boolean[] sent = new boolean[GLFW_KEYS.length];
    /** この押し始めから今までに、日本語入力が使ったキーか（変換中・変換を決めた直後） */
    private static final boolean[] imeUsed = new boolean[GLFW_KEYS.length];
    /** Minecraft に本当に届いたキー（GLFW キー番号 → 時刻） */
    private static final long[] realPress = new long[512];
    private static boolean synthetic;
    private static int logged;

    /** KeyboardHandler.keyPress に本当に届いたとき（自分で渡したものは数えない）。 */
    public static void sawKey(int key, int action) {
        if (!synthetic && key >= 0 && key < realPress.length && action != 0) {
            realPress[key] = System.nanoTime();
        }
    }

    public static boolean isSynthetic() {
        return synthetic;
    }

    /** 毎フレーム（ゲームのスレッド）。 */
    public static void poll() {
        if (failed || !CaramelChatFixFeature.keySupplementOn()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen == null || GLFW.glfwGetPlatform() != GLFW.GLFW_PLATFORM_X11) {
            java.util.Arrays.fill(down, false);
            return;
        }
        long window = mc.getWindow().getWindow();
        byte[] map = new byte[32];
        try {
            long dpy = GLFWNativeX11.glfwGetX11Display();
            if (dpy == 0) {
                return;
            }
            Pointer display = new Pointer(dpy);
            if (x11 == null) {
                x11 = Native.load("X11", X11.class);
            }
            if (keycodes == null) {
                keycodes = new int[KEYSYMS.length];
                for (int i = 0; i < KEYSYMS.length; i++) {
                    keycodes[i] = x11.XKeysymToKeycode(display, new NativeLong(KEYSYMS[i])) & 0xFF;
                }
            }
            x11.XQueryKeymap(display, map);
        } catch (Throwable t) {
            failed = true;
            CaramelImeGuard.debug("key poller disabled: " + t);
            return;
        }
        long now = System.nanoTime();
        boolean composing = CaramelImeGuard.isComposing() || CaramelImeGuard.justDone(200_000_000L);
        for (int i = 0; i < GLFW_KEYS.length; i++) {
            int kc = keycodes[i];
            boolean pressed = kc != 0 && (map[kc >> 3] & (1 << (kc & 7))) != 0;
            int key = GLFW_KEYS[i];
            // 押し始めてから、本当に Minecraft に届いたか
            boolean delivered = realPress[key] != 0 && realPress[key] >= downAt[i] - 100_000_000L;
            if (pressed && !down[i]) {
                down[i] = true;
                downAt[i] = now;
                sent[i] = false;
                imeUsed[i] = composing;
            } else if (pressed) {
                if (composing) {
                    imeUsed[i] = true;
                }
                if (delivered || imeUsed[i]) {
                    continue;
                }
                if (!sent[i] && now - downAt[i] >= 30_000_000L) {
                    send(mc, window, key, GLFW.GLFW_PRESS);
                    sent[i] = true;
                    lastRepeat[i] = now;
                } else if (sent[i] && now - downAt[i] >= REPEAT_DELAY && now - lastRepeat[i] >= REPEAT_EVERY) {
                    send(mc, window, key, GLFW.GLFW_REPEAT);
                    lastRepeat[i] = now;
                }
            } else if (down[i]) {
                down[i] = false;
                if (!delivered && !composing && !imeUsed[i] && !sent[i]) {
                    send(mc, window, key, GLFW.GLFW_PRESS); // すぐ離した
                    sent[i] = true;
                }
                if (sent[i]) {
                    send(mc, window, key, GLFW.GLFW_RELEASE);
                }
                sent[i] = false;
            }
        }
    }

    private static void send(Minecraft mc, long window, int key, int action) {
        if (logged++ < 200) {
            CaramelImeGuard.debug("poller sends key=" + key + " action=" + action);
        }
        synthetic = true;
        try {
            mc.keyboardHandler.keyPress(window, key, GLFW.glfwGetKeyScancode(key), action, 0);
        } finally {
            synthetic = false;
        }
    }
}
