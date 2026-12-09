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
        debug("preedit done");
    }

    // ---- 調査用のログ（beta だけ。キーがどこからチャットに届くかを調べる）
    private static int logged;
    private static volatile long lastActivity = Long.MIN_VALUE / 2;

    public static void debug(String message) {
        if (!CaramelChatFixFeature.active()) {
            return;
        }
        lastActivity = System.nanoTime();
        if (logged++ < 400) {
            com.eeeeeeruki.minecrafttweak.MinecraftTweak.LOGGER.info("[twEEk caramel] {}", message);
        }
    }

    /** caramelChat が最近（2秒以内）動いていたか。 */
    public static boolean recentlyActive() {
        return System.nanoTime() - lastActivity < 2_000_000_000L;
    }

    public static void debugKey(int key, int action, boolean blocked) {
        debug("key=" + key + " action=" + action + " composing=" + composing
                + " sinceDone=" + ((System.nanoTime() - lastDone) / 1_000_000) + "ms blocked=" + blocked);
    }

    // ---- チャットを開いたキーの文字（T や /）が、日本語入力を通って遅れて届き、チャットに入ってしまうのを防ぐ
    private static volatile long chatOpenedAt = Long.MIN_VALUE / 2;
    private static volatile String openChar;

    /** チャット画面を開くとき（defaultText はコマンドのキーなら "/"）。 */
    public static void chatOpened(String defaultText) {
        String c;
        if (defaultText != null && !defaultText.isEmpty()) {
            c = defaultText;
        } else {
            try {
                c = net.minecraft.client.Minecraft.getInstance().options.keyChat.getTranslatedKeyMessage().getString();
            } catch (Throwable t) {
                c = "t";
            }
        }
        openChar = c;
        chatOpenedAt = System.nanoTime();
    }

    /** いま届いた文字が、チャットを開いたキーの文字なら true（1回だけ）。 */
    public static boolean shouldDropChar(String input) {
        String c = openChar;
        if (c == null || input == null || System.nanoTime() - chatOpenedAt > 300_000_000L || !CaramelChatFixFeature.dropOpenKeyOn()) {
            return false;
        }
        if (input.equalsIgnoreCase(c)) {
            openChar = null;
            debug("dropped chat-open key char \"" + input + "\"");
            return true;
        }
        return false;
    }

    /** 変換中か（変換前の文字や候補が出ている間）。 */
    private static volatile boolean composing;

    /** 変換を決めてからまだ少ししか経っていないか。 */
    public static boolean justDone(long withinNanos) {
        return System.nanoTime() - lastDone <= withinNanos;
    }

    public static boolean isComposing() {
        return composing;
    }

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
        if (!CaramelChatFixFeature.blockImeKeysOn()) {
            return false;
        }
        if (composing) {
            return true;
        }
        return imeKey && System.nanoTime() - lastDone <= WINDOW_NANOS;
    }
}
