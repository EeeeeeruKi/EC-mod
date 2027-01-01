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
 * メンション（前の Mention Mod をまとめたもの）。
 * チャットで @プレイヤー・@OP・@everyone（OPだけ）でメンションでき、名前に色が付き、メンションされた人には音と通知が届く。
 * 「@」キーでメンションを打ち始められ、@ を打つと候補が出る。チャットを右クリックすると、そのメッセージへの返信になる。
 * Call AI があれば @ai で AI に話しかけられ、What Are They Up To（Watut）があれば「入力中」「返信中」を日本語で出す。
 *
 * サーバーとクライアントの両方に入れて使う。ゑるきが選んだ大事な版（Forge 1.18.2・1.20.1、NeoForge 1.21.1）だけで動き、
 * ほかの版では「この版では使えません」になる（番号と設定コードをそろえるために残している）。
 */
public class MentionFeature extends Feature {
    public static MentionFeature INSTANCE;
    public ModConfigSpec.BooleanValue sound;
    public ModConfigSpec.BooleanValue desktopNotify;
    public ModConfigSpec.BooleanValue suggestions;
    public ModConfigSpec.BooleanValue reply;

    public MentionFeature() {
        super("mention", FeatureCategory.CLIENT,
                "Mentions in chat: @player, @OP and @everyone (OP only) are colored and the mentioned players get a sound and a notification. Type @ for suggestions, right-click a chat message to reply.");
        INSTANCE = this;
    }

    @Override
    public com.eeeeeeruki.minecrafttweak.core.FeatureSide side() {
        return com.eeeeeeruki.minecrafttweak.core.FeatureSide.SERVER; // メンションはサーバーとプレイヤーの両方に要る
    }

    /** オン/オフはサーバーが決める。OP（レベル3以上）は、クライアントの画面からサーバーの設定を変えられる。 */
    @Override
    public boolean hostControlled() {
        return true;
    }

    @Override
    public boolean available() {
//#if MENTION and NEOFORGE
        return !net.neoforged.fml.ModList.get().isLoaded("mentionmod");
//#elif MENTION
        return !net.minecraftforge.fml.ModList.get().isLoaded("mentionmod");
//#else
        return false;
//#endif
    }

    @Override
    protected void addOptions(ModConfigSpec.Builder builder) {
        sound = boolOption(builder, "sound", "Play a sound when you are mentioned.", true);
        localOption();
        desktopNotify = boolOption(builder, "desktop_notify", "When Minecraft is in the background, show a Windows notification and flash the taskbar.", false);
        localOption();
        suggestions = boolOption(builder, "suggestions", "Show suggestions (players, @OP, @everyone, @ai) when you type @ in chat.", true);
        localOption();
        reply = boolOption(builder, "reply", "Right-click a chat message to reply to it.", true);
        localOption();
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

    @Override
    public void register(IEventBus modBus) {
//#if MENTION
        if (available()) {
            com.eeeeeeruki.minecrafttweak.mention.MentionSetup.init(modBus);
        }
//#endif
    }

    @Override
    public void registerClient(IEventBus modBus) {
//#if MENTION
        if (available()) {
            com.eeeeeeruki.minecrafttweak.mention.MentionSetup.initClient(modBus);
        }
//#endif
    }
}
