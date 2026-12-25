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
 * AFKモード。キーか /afk で始める。
 * - 待機状態（初期 5 分）: 動けないだけ。少しずつ半透明になる。攻撃はいつもどおり受ける。
 * - AFK状態: 見えることと動けないこと以外はスペクテイターと同じ（当たり判定がない）。トゲの鎧のダメージだけは入る。
 * 中身は server/afk と client/afk と mixin/afk。
 */
public class AfkFeature extends Feature {
    public static AfkFeature INSTANCE;
    public ModConfigSpec.IntValue waitSeconds;
    public ModConfigSpec.IntValue opacity;
    public ModConfigSpec.IntValue simulationDistance;
    public ModConfigSpec.BooleanValue halfRate;
    public ModConfigSpec.BooleanValue farms;
    public ModConfigSpec.IntValue holdSeconds;
    public ModConfigSpec.BooleanValue notice;
    public ModConfigSpec.IntValue autoMinutes;

    public AfkFeature() {
        super("afk", FeatureCategory.WORLD,
                "AFK mode (/afk or a key): you cannot move and slowly turn translucent. After a while you have no hitbox: mobs ignore you and attacks pass through (except thorns).");
        INSTANCE = this;
    }

    @Override
    public boolean available() {
//#if AFK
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
        waitSeconds = intOption(builder, "wait_seconds", "Seconds on standby before the player becomes AFK.", 300, 5, 3600);
        opacity = intOption(builder, "opacity", "How visible an AFK player is, in percent. The player fades to this during standby.", 50, 15, 100);
        simulationDistance = intOption(builder, "simulation_distance", "Simulation distance (chunks) around AFK players. The server's own distance is used if it is shorter.", 4, 2, 32);
        halfRate = boolOption(builder, "half_rate", "Send data to AFK players half as often (every other tick).", true);
        farms = boolOption(builder, "farms", "Keep crops growing and mobs spawning around AFK players. If off, they stop like around spectators.", true);
        holdSeconds = intOption(builder, "hold_seconds", "Hold any key for this many seconds to come back.", 2, 1, 10);
        localOption();
        notice = boolOption(builder, "notice", "Show a chat message and a toast when you become AFK.", true);
        localOption();
        // 番号（設定コード）がずれないように、いちばん後ろに足す
        autoMinutes = intOption(builder, "auto_minutes", "Go AFK (standby) automatically after this many minutes without any input. 0 = never.", 0, 0, 180);
    }

    @Override
    public void register(IEventBus modBus) {
//#if AFK
        com.eeeeeeruki.minecrafttweak.network.AfkNetwork.register(modBus);
        com.eeeeeeruki.minecrafttweak.server.afk.AfkManager.init();
//#endif
    }

    @Override
    public void registerClient(IEventBus modBus) {
//#if AFK
        com.eeeeeeruki.minecrafttweak.client.afk.AfkClient.init(modBus);
//#endif
    }

    public static boolean on() {
        return INSTANCE != null && INSTANCE.available() && INSTANCE.isEnabled();
    }

    /** 自動でAFKモードにするまでの分（0 = しない）。ほかの人のサーバーでは、サーバーの設定に合わせる。 */
    public static int autoMinutes() {
        return (int) com.eeeeeeruki.minecrafttweak.core.HostSettings.number("afk", "auto_minutes", get(INSTANCE.autoMinutes, 0));
    }

    /** 復帰する長押しの秒数。ほかの人のサーバーでは、サーバーの設定に合わせる。 */
    public static int holdSeconds() {
        return (int) com.eeeeeeruki.minecrafttweak.core.HostSettings.number("afk", "hold_seconds", get(INSTANCE.holdSeconds, 2));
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
