//#file-if not LEGACY
package com.eeeeeeruki.minecrafttweak.client;

import com.eeeeeeruki.minecrafttweak.feature.fixes.CaramelChatFixFeature;

/**
 * caramelChat の修正（入力）: 日本語入力で変換を決めたとき（Enter）や候補を選んだとき（Tab）などのキーが、
 * そのまま Minecraft にも届いて、チャットが送られたり補完されたりするのを防ぐ。
 * caramelChat（X11）は変換が終わった瞬間にキーの受け取りを Minecraft に戻すので、
 * 同じキー入力が続けて Minecraft に届いてしまう。変換が終わってすぐのそのキーだけを捨てる。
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

    /** このキーを Minecraft に渡さないか。Enter・テンキーの Enter・Tab・Esc・BackSpace だけ。 */
    public static boolean shouldBlock(int key) {
        if (key != 257 && key != 335 && key != 258 && key != 256 && key != 259) {
            return false;
        }
        if (System.nanoTime() - lastDone > WINDOW_NANOS) {
            return false;
        }
        return CaramelChatFixFeature.active();
    }
}
