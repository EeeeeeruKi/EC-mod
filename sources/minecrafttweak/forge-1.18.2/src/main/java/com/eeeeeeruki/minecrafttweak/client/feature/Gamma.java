package com.eeeeeeruki.minecrafttweak.client.feature;

import com.eeeeeeruki.minecrafttweak.feature.client.BrightGammaFeature;
import net.minecraft.client.Minecraft;

/** 明るさの差しかえ。設定の画面を開いている間と、設定を保存するときは、自分の「明るさ」の値のままにする。 */
public final class Gamma {
    private static boolean saving;

    private Gamma() {
    }

    public static void saving(boolean value) {
        saving = value;
    }

    private static boolean active() {
        Minecraft mc = Minecraft.getInstance();
        // ゲームが止まる画面（ポーズ・設定など）では、明るさのつまみに本当の値が出るようにする
        return !saving && mc != null && mc.options != null && mc.level != null
                && (mc.screen == null || !mc.screen.isPauseScreen()) && BrightGammaFeature.on();
    }

    /** 描くときに使う明るさ（1.0 = 100%）。own は自分の設定。 */
    public static double value(double own) {
        return active() ? Math.max(own, BrightGammaFeature.INSTANCE.limited("gamma") / 100.0) : own;
    }
}
