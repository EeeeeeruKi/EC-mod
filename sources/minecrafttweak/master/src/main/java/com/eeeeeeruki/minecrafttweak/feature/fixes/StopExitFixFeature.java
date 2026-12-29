package com.eeeeeeruki.minecrafttweak.feature.fixes;

import com.eeeeeeruki.minecrafttweak.core.Feature;
import com.eeeeeeruki.minecrafttweak.core.FeatureCategory;
import com.eeeeeeruki.minecrafttweak.core.FeatureSide;
import com.eeeeeeruki.minecrafttweak.platform.ModConfigSpec;
//#if EXITFIX
import com.eeeeeeruki.minecrafttweak.server.StopExitWatcher;
import net.neoforged.bus.api.IEventBus;
//#endif

/**
 * 表示しない機能 #4（最初からオン）。
 * 専用サーバーの停止が終わってもプロセスが残るとき、残っているスレッドをログに出して終了させる。
 */
public final class StopExitFixFeature extends Feature {
    private ModConfigSpec.IntValue seconds;

    public StopExitFixFeature() {
        super("stop_exit_fix", FeatureCategory.FIXES, true,
                "[#4] If the dedicated server process is still alive after the server has stopped, logs the remaining threads "
                        + "and exits.\n"
                        + "NeoForge 1.21.1 only.\n"
                        + "専用サーバーの停止後にプロセスが残るとき、残ったスレッドをログに出して終了させます。\n"
                        + "NeoForge 1.21.1 だけで動きます。");
    }

    @Override
    protected void addOptions(ModConfigSpec.Builder builder) {
        seconds = intOption(builder, "seconds", "Seconds to wait after the server has stopped before exiting.\nサーバーが停止してから終了させるまで待つ秒数です。", 20, 5, 600);
    }

    @Override
    public boolean hiddenFeature() {
        return true;
    }

    @Override
    public FeatureSide side() {
        return FeatureSide.SERVER;
    }

    @Override
    public boolean available() {
        //#if EXITFIX
        return true;
        //#else
        return false;
        //#endif
    }
//#if EXITFIX

    @Override
    public void register(IEventBus modBus) {
        StopExitWatcher.init(this, () -> seconds.get());
    }
//#endif
}
