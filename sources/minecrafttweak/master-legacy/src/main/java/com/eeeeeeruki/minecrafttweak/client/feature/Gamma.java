package com.eeeeeeruki.minecrafttweak.client.feature;

import com.eeeeeeruki.minecrafttweak.feature.client.BrightGammaFeature;
import net.minecraft.client.Minecraft;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

/** 明るさの差しかえ（1.12.2 版）。描いている間だけ設定の値を上げて、描き終わったら自分の値に戻す。 */
public final class Gamma {
    private static boolean registered;
    private static boolean changed;
    private static float own;

    private Gamma() {
    }

    public static void register() {
        if (!registered) {
            registered = true;
            MinecraftForge.EVENT_BUS.register(new Handler());
        }
    }

    public static final class Handler {
        @SubscribeEvent(priority = EventPriority.LOWEST)
        public void onRender(TickEvent.RenderTickEvent event) {
            Minecraft mc = Minecraft.getMinecraft();
            if (event.phase == TickEvent.Phase.END) {
                if (changed) {
                    changed = false;
                    mc.gameSettings.gammaSetting = own;
                }
                return;
            }
            // ゲームが止まる画面（ポーズ・設定など）では、明るさのつまみに本当の値が出るようにする
            if (!changed && mc.world != null && (mc.currentScreen == null || !mc.currentScreen.doesGuiPauseGame()) && BrightGammaFeature.on()) {
                own = mc.gameSettings.gammaSetting;
                mc.gameSettings.gammaSetting = Math.max(own, (float) (BrightGammaFeature.INSTANCE.limited("gamma") / 100.0));
                changed = true;
            }
        }
    }
}
