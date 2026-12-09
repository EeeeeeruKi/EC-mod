//#file-if not LEGACY
package com.eeeeeeruki.minecrafttweak.client;

import com.eeeeeeruki.minecrafttweak.feature.fixes.CaramelChatFixFeature;

/**
 * caramelChat の修正（入力）: 日本語入力で変換を決めたとき（Enter）や候補を選んだとき（Tab）などのキーが、
 * そのまま Minecraft にも届いて、チャットが送られたり補完されたりするのを防ぐ。
 * 変換中（変換前の文字や候補が出ている間）は、日本語入力が使うキーを Minecraft に渡さない。
 * また caramelChat（X11）は変換が終わった瞬間にキーの受け取りを Minecraft に戻すので、
 * 変換を決めたキーが続けて届くことがある。変換が終わってすぐのそのキーも捨てる。
 */
public final class CaramelImeGuard {
    private CaramelImeGuard() {
    }

    /** 変換が終わってから、キーを捨てる時間（ナノ秒） */
    private static final long WINDOW_NANOS = 150_000_000L;
    private static volatile long lastDone = Long.MIN_VALUE / 2;

    /** caramelChat が「変換が終わった」としてキーの受け取りを戻したとき。 */
    public static void preeditDone() {
        lastDone = System.nanoTime();
    }

    /** 変換中か（変換前の文字や候補が出ている間）。 */
    private static volatile boolean composing;

    public static void composing(boolean value) {
        boolean was = composing;
        composing = value;
        if (was && !value) {
            preeditDone();
        }
    }

    /**
     * このキーを Minecraft に渡さないか。
     * - 変換中: Enter・Tab・Esc・BackSpace・Delete・矢印・Home/End・PageUp/PageDown（日本語入力が使うキー）
     * - 変換が終わってすぐ: Enter・テンキーの Enter・Tab・Esc・BackSpace（変換を決めたキーが続けて届くのを捨てる）
     */
    public static boolean shouldBlock(int key) {
        boolean imeKey = key == 257 || key == 335 || key == 258 || key == 256 || key == 259;
        boolean editKey = key == 261 || (key >= 262 && key <= 269);
        if (!imeKey && !editKey) {
            return false;
        }
        if (!CaramelChatFixFeature.active()) {
            return false;
        }
        if (composing) {
            return true;
        }
        return imeKey && System.nanoTime() - lastDone <= WINDOW_NANOS;
    }
}
