package com.eeeeeeruki.minecrafttweak.feature.world;

import com.eeeeeeruki.minecrafttweak.core.Feature;
import com.eeeeeeruki.minecrafttweak.core.FeatureCategory;
//#if NEO21
import net.neoforged.bus.api.IEventBus;
//#elif FORGELIKE
import net.minecraftforge.eventbus.api.IEventBus;
//#else
import com.eeeeeeruki.minecrafttweak.platform.IEventBus;
//#endif

/** /gamerule で、server.properties の設定（pvp や allow-flight など）も変えられるようにする。中身は server/easy。 */
public class EasySettingsFeature extends Feature {
    public static EasySettingsFeature INSTANCE;

    public EasySettingsFeature() {
        super("easy_server_settings", FeatureCategory.WORLD,
                "Lets operators (level 3+) change some server.properties settings (pvp, allow-flight, view-distance...) with /gamerule on a dedicated server, without a restart.");
        INSTANCE = this;
    }

    @Override
    public boolean available() {
//#if EASYSET
        return true;
//#else
        return false;
//#endif
    }

    @Override
    public boolean hostControlled() {
        return true;
    }

    @Override
    public void register(IEventBus modBus) {
//#if EASYSET
        com.eeeeeeruki.minecrafttweak.server.easy.EasySettingsCommand.init();
//#endif
    }

    /** サーバーでの設定（コマンドはサーバーでだけ動く） */
    public static boolean on() {
        return INSTANCE != null && INSTANCE.available() && INSTANCE.isEnabledLocally();
    }
}
