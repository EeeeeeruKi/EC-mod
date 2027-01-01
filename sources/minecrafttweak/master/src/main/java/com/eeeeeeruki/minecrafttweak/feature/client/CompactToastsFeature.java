package com.eeeeeeruki.minecrafttweak.feature.client;

import com.eeeeeeruki.minecrafttweak.core.Feature;
import com.eeeeeeruki.minecrafttweak.core.FeatureCategory;
//#if NEO21
import net.neoforged.bus.api.IEventBus;
//#elif FORGELIKE
import net.minecraftforge.eventbus.api.IEventBus;
//#else
import com.eeeeeeruki.minecrafttweak.platform.IEventBus;
//#endif
import com.eeeeeeruki.minecrafttweak.platform.ModConfigSpec;

/**
 * トーストをコンパクトにする（旧 Compact Toasts）。たくさん出たときは1件ずつ1行にまとめ、同時に表示できる数も増やす。
 * 中身は client/toast。
 */
public class CompactToastsFeature extends Feature {
    public static CompactToastsFeature INSTANCE;
    public ModConfigSpec.IntValue maxToasts;
    public ModConfigSpec.IntValue compactThreshold;
    public ModConfigSpec.IntValue headerMode;

    public CompactToastsFeature() {
        super("compact_toasts", FeatureCategory.CLIENT,
                "Compact toasts: when many toasts are showing, shows each as one short row, and allows more toasts at once.");
        INSTANCE = this;
    }

    @Override
    public boolean available() {
//#if TOAST
        return true;
//#else
        return false;
//#endif
    }

    @Override
    protected void addOptions(ModConfigSpec.Builder builder) {
        maxToasts = intOption(builder, "max_toasts", "How many toasts can show at once (vanilla is 5).", 20, 1, 50);
        compactThreshold = intOption(builder, "compact_threshold", "When this many toasts are showing, each one becomes a single row. Set it above max_toasts to never compact.", 4, 1, 51);
        headerMode = intOption(builder, "header_mode", "In compact rows, show the heading (\"Advancement made!\" etc.) for the first 2 seconds: 0 = always, 1 = except advancements, 2 = never.", 1, 0, 2);
    }

    /** サーバーは、これを禁止できる（その他の設定 → サーバー設定）。 */
    @Override
    public boolean bannable() {
        return true;
    }

    public static boolean on() {
        return INSTANCE != null && INSTANCE.available() && INSTANCE.isEnabled();
    }

    @Override
    public void registerClient(IEventBus modBus) {
//#if TOAST
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
                (net.neoforged.neoforge.client.event.ClientTickEvent.Pre e) -> com.eeeeeeruki.minecrafttweak.client.toast.ToastInstaller.tick());
//#endif
    }
}
