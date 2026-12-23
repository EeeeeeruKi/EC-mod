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
import com.eeeeeeruki.minecrafttweak.platform.ModConfigSpec;

/**
 * サーバーの再起動の予告と、自動の再接続。
 * - サーバー: /minecrafttweak restart &lt;分&gt; か、決めた時刻に再起動を予告して、時間になったら止める（立ち上げなおすのは lazymc（入りなおした時にサーバーを起こす）や起動スクリプト）。
 * - プレイヤー: 予告をチャット・トースト・読み上げで知らせて、再起動で切れたときだけ自動で入りなおす。
 * 中身は server/restart と client/restart。
 */
public class RestartNoticeFeature extends Feature {
    public static RestartNoticeFeature INSTANCE;
    public ModConfigSpec.ConfigValue<String> times;
    public ModConfigSpec.ConfigValue<String> warnings;
    public ModConfigSpec.BooleanValue showChat;
    public ModConfigSpec.BooleanValue showToast;
    public ModConfigSpec.BooleanValue readAloud;
    public ModConfigSpec.BooleanValue autoReconnect;
    public ModConfigSpec.IntValue reconnectDelay;
    public ModConfigSpec.IntValue reconnectTimeout;

    public RestartNoticeFeature() {
        super("restart_notice", FeatureCategory.MANAGEMENT,
                "Restart notices: warns players before the server restarts (by /minecrafttweak restart or at set times) and reconnects them automatically after the restart.");
        INSTANCE = this;
    }

    @Override
    public boolean available() {
//#if RESTART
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
    protected void addOptions(ModConfigSpec.Builder builder) {
        times = stringOption(builder, "times", "Server: restart every day at these times (24h, the server PC's clock), separated by commas, e.g. 04:00,16:00. Empty: only /minecrafttweak restart.", "");
        warnings = stringOption(builder, "warnings", "Server: how many seconds before the restart to warn, separated by commas.", "600,300,60,30,10,5,3,2,1");
        showChat = boolOption(builder, "show_chat", "Show the warnings in chat.", true);
        localOption();
        showToast = boolOption(builder, "show_toast", "Show the warnings as a toast.", true);
        localOption();
        readAloud = boolOption(builder, "read_aloud", "Read the warnings aloud (needs \"Voice reading\" to be on).", true);
        localOption();
        autoReconnect = boolOption(builder, "auto_reconnect", "Reconnect automatically when the server restarts (only for restarts announced by this mod).", true);
        localOption();
        reconnectDelay = intOption(builder, "reconnect_delay", "Seconds to wait before the first reconnect attempt (later attempts every 10 seconds).", 20, 5, 300);
        localOption();
        reconnectTimeout = intOption(builder, "reconnect_timeout", "Give up reconnecting after this many seconds.", 600, 30, 1800);
        localOption();
    }

    @Override
    public void register(IEventBus modBus) {
//#if RESTART
        com.eeeeeeruki.minecrafttweak.network.RestartNetwork.register(modBus);
        com.eeeeeeruki.minecrafttweak.server.restart.RestartScheduler.init();
//#endif
    }

    @Override
    public void registerClient(IEventBus modBus) {
//#if RESTART
        com.eeeeeeruki.minecrafttweak.client.restart.RestartClient.init();
//#endif
    }

    public static boolean on() {
        return INSTANCE != null && INSTANCE.available() && INSTANCE.isEnabled();
    }

    /** 設定の値（読めないときは def）。 */
    public static <T> T get(ModConfigSpec.ConfigValue<T> value, T def) {
        try {
            return value == null ? def : value.get();
        } catch (Exception e) {
            return def;
        }
    }
}
