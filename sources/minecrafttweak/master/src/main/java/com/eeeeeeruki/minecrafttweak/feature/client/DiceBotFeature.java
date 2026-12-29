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
    public ModConfigSpec.BooleanValue diceEffect;
    public ModConfigSpec.BooleanValue diceSound;
    public ModConfigSpec.DoubleValue soundCooldown;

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
        diceEffect = boolOption(builder, "dice_effect", "Throw 3D dice from the player that show the rolled result (nearby players with this mod see them).", true);
        diceSound = boolOption(builder, "dice_sound", "Play a dice sound when dice are rolled (nearby players with this mod hear it).", true);
        soundCooldown = doubleOption(builder, "sound_cooldown", "Seconds before the same player's dice sound plays again.", 3.0, 0.0, 60.0);
    }

    @Override
//#if NEO21
    public void registerClient(net.neoforged.bus.api.IEventBus modBus) {
//#elif FORGELIKE
    public void registerClient(net.minecraftforge.eventbus.api.IEventBus modBus) {
//#else
    public void registerClient(com.eeeeeeruki.minecrafttweak.platform.IEventBus modBus) {
//#endif
//#if DICE_FX
        // サーバーから届いたダイスは、自分の設定に関係なく見せる（届いたこと自体が、サーバーで BCDice が動いているしるし）
        com.eeeeeeruki.minecrafttweak.client.DiceEffects.init();
//#endif
    }

    @Override
    public void register(IEventBus modBus) {
//#if NEO21
        NeoForge.EVENT_BUS.addListener((ServerChatEvent e) -> DiceBot.onChat(e.getPlayer(), e.getRawText()));
//#elif FORGE and MC>=11900 and MC<11903
        // 打っている途中の「プレビュー」では振らない
        MinecraftForge.EVENT_BUS.addListener((ServerChatEvent.Submitted e) -> DiceBot.onChat(e.getPlayer(), e.getRawText()));
//#elif FORGELIKE
        MinecraftForge.EVENT_BUS.addListener((ServerChatEvent e) -> DiceBot.onChat(e.getPlayer(), e.getRawText()));
//#else
        ServerMessageEvents.CHAT_MESSAGE.register((message, sender, params) -> DiceBot.onChat(sender, message.signedContent()));
//#endif
    }
}
