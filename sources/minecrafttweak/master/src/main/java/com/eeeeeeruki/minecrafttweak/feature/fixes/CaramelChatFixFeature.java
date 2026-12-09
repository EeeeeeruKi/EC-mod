package com.eeeeeeruki.minecrafttweak.feature.fixes;

import com.eeeeeeruki.minecrafttweak.core.Feature;
import com.eeeeeeruki.minecrafttweak.core.FeatureCategory;

import com.eeeeeeruki.minecrafttweak.platform.ModConfigSpec;

/**
 * caramelChat の修正（最初はオフ。caramelChat が入っていなくても設定には出す）。
 * - Linux（X11）で日本語入力など（XIM）が使えない環境だと、caramelChat が起動中に libX11 の中で落ちる（終了コード 6）のを防ぐ。
 * - 変換を決めた Enter・Tab などがチャットにも届くのを止める（block_ime_keys）。
 * - チャットを開いたキーの文字が入力欄に入るのを消す（drop_open_key）。
 * - 日本語入力が返さなかった BackSpace・Esc などを代わりに Minecraft に渡す（key_supplement、最初はオフ）。
 * 中身は mixin/compat/Caramel*Mixin と client/CaramelX11Probe・CaramelImeGuard・CaramelKeyPoller。
 */
public class CaramelChatFixFeature extends Feature {
    public static CaramelChatFixFeature INSTANCE;
    public ModConfigSpec.BooleanValue blockImeKeys;
    public ModConfigSpec.BooleanValue dropOpenKey;
    public ModConfigSpec.BooleanValue keySupplement;

    public CaramelChatFixFeature() {
        super("caramel_chat_fix", FeatureCategory.FIXES, false,
                "Fixes for caramelChat: stops the crash (exit code 6) on Linux X11 when no input method (XIM) is available, and keeps IME keys out of the chat. Does nothing without caramelChat.");
        INSTANCE = this;
    }

    @Override
    protected void addOptions(ModConfigSpec.Builder builder) {
        blockImeKeys = boolOption(builder, "block_ime_keys", "Stop Enter, Tab and similar keys used by the input method (while converting) from also reaching the chat.", true);
        dropOpenKey = boolOption(builder, "drop_open_key", "Remove the character of the key used to open the chat from the chat box.", true);
        keySupplement = boolOption(builder, "key_supplement", "Linux X11 only: pass BackSpace, Esc, Enter and similar keys to Minecraft when the input method keeps them.", false);
    }

    @Override
    public com.eeeeeeruki.minecrafttweak.core.FeatureSide side() {
        return com.eeeeeeruki.minecrafttweak.core.FeatureSide.CLIENT; // caramelChat は自分の画面だけ
    }

    /** 設定にはいつも出す（caramelChat が入っていないときは何もしない）。 */
    @Override
    public boolean available() {
//#if LEGACY
        return false;
//#else
        return true;
//#endif
    }

    private static Boolean installed;

    /** caramelChat が入っているか。 */
    public static boolean installed() {
        if (installed == null) {
//#if LEGACY
            installed = false;
//#else
            boolean found;
            try {
                Class.forName("moe.caramel.chat.driver.IController", false, CaramelChatFixFeature.class.getClassLoader());
                found = true;
            } catch (Throwable e) {
                found = false;
            }
            installed = found;
//#endif
        }
        return installed;
    }

    /** caramelChat が入っていて、この修正がオンか。 */
    public static boolean active() {
        return INSTANCE != null && installed() && INSTANCE.isEnabled();
    }

    private static boolean option(ModConfigSpec.BooleanValue value) {
        try {
            return value != null && value.get();
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean blockImeKeysOn() {
        return active() && option(INSTANCE.blockImeKeys);
    }

    public static boolean dropOpenKeyOn() {
        return active() && option(INSTANCE.dropOpenKey);
    }

    public static boolean keySupplementOn() {
        return active() && option(INSTANCE.keySupplement);
    }
}
