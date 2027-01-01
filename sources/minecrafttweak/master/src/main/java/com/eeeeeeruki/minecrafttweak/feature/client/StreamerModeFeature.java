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
 * 配信者モード（自分の画面だけ。サーバーやほかの人には何も送らない）。
 * - ほかのプレイヤーの名前を、決めた名前（最初は「プレイヤー1」など）に置きかえる。チャット・タブリスト・頭の上の名札・看板など、
 *   画面に出る文字すべてが対象（文字を描くところで置きかえる）。
 * - ほかのプレイヤーのスキンを、config/minecrafttweak/skins/ の画像か Minecraft の初期スキンに置きかえる。
 *   はじめて見た人にはランダムで決まり、UUID ごとに config/minecrafttweak/streamer_players.json に残る。
 *   プレイヤーごとの名前とスキンは、詳細設定の画面の「プレイヤーごとの設定」から変えられる。
 * - サーバーのアドレス（IP）を、画面に出る文字とサーバーの追加・直接接続の入力欄で隠す。
 */
public class StreamerModeFeature extends Feature {
    public static StreamerModeFeature INSTANCE;
    public ModConfigSpec.BooleanValue names;
    public ModConfigSpec.BooleanValue keepOwnName;
    public ModConfigSpec.ConfigValue<String> nameFormat;
    public ModConfigSpec.BooleanValue skins;
    public ModConfigSpec.BooleanValue defaultSkins;
    public ModConfigSpec.BooleanValue hideCapes;
    public ModConfigSpec.BooleanValue hideIp;

    public StreamerModeFeature() {
        super("streamer_mode", FeatureCategory.CLIENT,
                "Streamer mode: replace other players' names and skins, and hide server addresses (only on your screen).");
        INSTANCE = this;
    }

    @Override
    public boolean available() {
//#if STREAMER
        return true;
//#else
        return false;
//#endif
    }

    @Override
    protected void addOptions(ModConfigSpec.Builder builder) {
        names = boolOption(builder, "names", "Replace other players' names everywhere on the screen.", true);
        keepOwnName = boolOption(builder, "keep_own_name", "Keep your own name as it is.", true);
        nameFormat = stringOption(builder, "name_format",
                "Name given to players seen for the first time. {n} becomes a number. Empty: the language's default (Player {n}).", "");
        skins = boolOption(builder, "skins", "Replace other players' skins (images in config/minecrafttweak/skins/ and the default skins).", true);
        defaultSkins = boolOption(builder, "default_skins", "Use Minecraft's default skins (Steve, Alex, ...) as choices too.", true);
        hideCapes = boolOption(builder, "hide_capes", "Hide the capes of players whose skin is replaced.", true);
        hideIp = boolOption(builder, "hide_ip", "Hide server addresses on the screen and in the server address boxes.", true);
    }

    /** サーバーは、これを禁止できる（その他の設定 → サーバー設定）。 */
    @Override
    public boolean bannable() {
        return true;
    }

    /** この機能がいま動くか。 */
    public static boolean on() {
        return INSTANCE != null && INSTANCE.available() && INSTANCE.isEnabled();
    }

    /** 詳細設定のオン/オフ（機能がオフなら false）。 */
    public static boolean option(ModConfigSpec.BooleanValue value) {
        if (!on() || value == null) {
            return false;
        }
        try {
            return value.get();
        } catch (Exception e) {
            return false;
        }
    }

    public static String format() {
        try {
            return INSTANCE == null || INSTANCE.nameFormat == null ? "" : INSTANCE.nameFormat.get();
        } catch (Exception e) {
            return "";
        }
    }

    @Override
    public void registerClient(IEventBus modBus) {
//#if STREAMER
        com.eeeeeeruki.minecrafttweak.client.streamer.StreamerMode.init(this);
//#endif
    }
}
