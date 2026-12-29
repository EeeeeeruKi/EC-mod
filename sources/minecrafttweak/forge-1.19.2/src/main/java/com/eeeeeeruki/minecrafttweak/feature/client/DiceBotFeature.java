package com.eeeeeeruki.minecrafttweak.feature.client;

import com.eeeeeeruki.minecrafttweak.core.Feature;
import com.eeeeeeruki.minecrafttweak.core.FeatureCategory;
import com.eeeeeeruki.minecrafttweak.server.DiceBot;
import net.minecraftforge.eventbus.api.IEventBus;
import com.eeeeeeruki.minecrafttweak.platform.ModConfigSpec;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.ServerChatEvent;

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
    public void registerClient(net.minecraftforge.eventbus.api.IEventBus modBus) {
        // サーバーから届いたダイスは、自分の設定に関係なく見せる（届いたこと自体が、サーバーで BCDice が動いているしるし）
        com.eeeeeeruki.minecrafttweak.client.DiceEffects.init();
    }

    @Override
    public void register(IEventBus modBus) {
        // 打っている途中の「プレビュー」では振らない
        MinecraftForge.EVENT_BUS.addListener((ServerChatEvent.Submitted e) -> DiceBot.onChat(e.getPlayer(), e.getRawText()));
    }
}
