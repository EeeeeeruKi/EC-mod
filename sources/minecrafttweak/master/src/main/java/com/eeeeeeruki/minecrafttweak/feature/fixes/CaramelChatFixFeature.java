package com.eeeeeeruki.minecrafttweak.feature.fixes;

import com.eeeeeeruki.minecrafttweak.core.Feature;
import com.eeeeeeruki.minecrafttweak.core.FeatureCategory;

/**
 * caramelChat の修正（最初からオン）。
 * Linux（X11）で日本語入力など（XIM）が使えない環境だと、caramelChat が起動中に libX11 の中で落ちる（終了コード 6）。
 * caramelChat が X11 用の部品を読み込む前に、XIM が開けるかを確かめ、開けないときは何もしない部品に差しかえる
 * （そのときは caramelChat の入力の補助だけが使えなくなり、ゲームは落ちない）。
 * 中身は mixin/compat/CaramelX11ControllerMixin と client/CaramelX11Probe。
 */
public class CaramelChatFixFeature extends Feature {
    public static CaramelChatFixFeature INSTANCE;

    public CaramelChatFixFeature() {
        super("caramel_chat_fix", FeatureCategory.FIXES, true,
                "Stops caramelChat from crashing the game (exit code 6) on Linux X11 when no input method (XIM) is available.");
        INSTANCE = this;
    }

    @Override
    public com.eeeeeeruki.minecrafttweak.core.FeatureSide side() {
        return com.eeeeeeruki.minecrafttweak.core.FeatureSide.CLIENT; // caramelChat は自分の画面だけ
    }

    /** caramelChat が入っているときだけ出す。 */
    @Override
    public boolean available() {
//#if LEGACY
        return false;
//#else
        try {
            Class.forName("moe.caramel.chat.driver.IController", false, CaramelChatFixFeature.class.getClassLoader());
            return true;
        } catch (Throwable e) {
            return false;
        }
//#endif
    }

    private static Boolean installed;

    /** caramelChat が入っていて、この修正がオンか。 */
    public static boolean active() {
        if (installed == null) {
            installed = INSTANCE != null && INSTANCE.available();
        }
        return installed && INSTANCE.isEnabled();
    }
}
