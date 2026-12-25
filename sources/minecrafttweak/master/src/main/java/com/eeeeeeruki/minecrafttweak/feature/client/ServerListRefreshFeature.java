package com.eeeeeeruki.minecrafttweak.feature.client;

import com.eeeeeeruki.minecrafttweak.core.Feature;
import com.eeeeeeruki.minecrafttweak.core.FeatureCategory;
import com.eeeeeeruki.minecrafttweak.platform.ModConfigSpec;

/** マルチプレイの一覧を、開いたまま自動で更新する。中身は client/serverlist と mixin/serverlist。 */
public class ServerListRefreshFeature extends Feature {
    public static ServerListRefreshFeature INSTANCE;
    public ModConfigSpec.IntValue seconds;

    public ServerListRefreshFeature() {
        super("server_list_refresh", FeatureCategory.CLIENT,
                "Keeps the multiplayer server list up to date while it is open. The old result stays until the new one arrives.");
        INSTANCE = this;
    }

    @Override
    public boolean available() {
//#if LISTREFRESH
        return true;
//#else
        return false;
//#endif
    }

    @Override
    protected void addOptions(ModConfigSpec.Builder builder) {
        seconds = intOption(builder, "seconds", "Seconds between updates.", 5, 2, 300);
    }

    public static boolean on() {
        return INSTANCE != null && INSTANCE.available() && INSTANCE.isEnabled();
    }

    public static long intervalMs() {
        try {
            return INSTANCE.seconds.get() * 1000L;
        } catch (Exception e) {
            return 5000L;
        }
    }
}
