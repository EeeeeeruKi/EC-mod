package com.eeeeeeruki.minecrafttweak.feature.client;

import com.eeeeeeruki.minecrafttweak.core.Feature;
import com.eeeeeeruki.minecrafttweak.core.FeatureCategory;
import com.eeeeeeruki.minecrafttweak.server.DiceBot;
//#if NEO21
import net.neoforged.bus.api.IEventBus;
//#elif FORGELIKE
import net.minecraftforge.eventbus.api.IEventBus;
//#else
import com.eeeeeeruki.minecrafttweak.platform.IEventBus;
//#endif
import com.eeeeeeruki.minecrafttweak.platform.ModConfigSpec;
//#if NEO21
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.ServerChatEvent;
//#elif FORGELIKE
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.ServerChatEvent;
//#else
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
//#endif

/**
 * BCDice（ダイスボット）。チャットにダイスのコマンド（例: 2D6, CCB<=50）を書くと、BCDice-API で振った結果をチャットに流す。
 * 「rccb」は、成功値を決めるロールと判定ロールをまとめて振るこのmodだけのコマンド。サーバーで動く。
 */
public class DiceBotFeature extends Feature {
    public static DiceBotFeature INSTANCE;
    public ModConfigSpec.ConfigValue<String> gameSystem;
    public ModConfigSpec.ConfigValue<String> apiUrl;

    public DiceBotFeature() {
        super("dice_bot", FeatureCategory.CLIENT,
                "BCDice dice bot: dice commands in chat (2D6, CCB<=50, ...) are rolled by the BCDice-API and the results are shown in chat. 'rccb' rolls a success value and then a CCB check.");
        INSTANCE = this;
    }

    @Override
    public com.eeeeeeruki.minecrafttweak.core.FeatureSide side() {
        return com.eeeeeeruki.minecrafttweak.core.FeatureSide.SERVER; // ダイスはサーバーが振る
    }

    /** サーバーで動く機能なので、ほかの人のサーバーではホストの設定に合わせる。 */
    @Override
    public boolean hostControlled() {
        return true;
    }

    @Override
    protected void addOptions(ModConfigSpec.Builder builder) {
        gameSystem = stringOption(builder, "game_system", "BCDice game system ID (Cthulhu, Cthulhu7th, SwordWorld2.5, DiceBot ...).", "Cthulhu");
        apiUrl = stringOption(builder, "api_url", "BCDice-API server URL.", "https://bcdice.onlinesession.app");
    }

    @Override
    public void register(IEventBus modBus) {
//#if NEO21
        NeoForge.EVENT_BUS.addListener((ServerChatEvent e) -> DiceBot.onChat(e.getPlayer(), e.getRawText()));
//#elif FORGELIKE
        MinecraftForge.EVENT_BUS.addListener((ServerChatEvent e) -> DiceBot.onChat(e.getPlayer(), e.getRawText()));
//#else
        ServerMessageEvents.CHAT_MESSAGE.register((message, sender, params) -> DiceBot.onChat(sender, message.signedContent()));
//#endif
    }
}
