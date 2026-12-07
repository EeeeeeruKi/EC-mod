package com.eeeeeeruki.minecrafttweak.feature.client;

import com.eeeeeeruki.minecrafttweak.core.Feature;
import com.eeeeeeruki.minecrafttweak.core.FeatureCategory;
import com.eeeeeeruki.minecrafttweak.network.LongChatNetwork;
//#if NEO21
import net.neoforged.bus.api.IEventBus;
//#elif FORGELIKE
import net.minecraftforge.eventbus.api.IEventBus;
//#else
import com.eeeeeeruki.minecrafttweak.platform.IEventBus;
//#endif
import com.eeeeeeruki.minecrafttweak.platform.ModConfigSpec;

/**
 * チャットの文字数を増やす。チャット欄に256文字より長く書けるようにする。
 *
 * - サーバーにもこのmodがあってこの機能がオン … 長い文を専用の通信でまるごと送る（チャットはサーバーが流し、コマンドはサーバーで実行する）。
 *   バニラのチャットの通信そのものは変えないので、このmodが入っていない人がいても切断されない。
 * - サーバーにこのmodがない … チャットは256文字ずつに分けて1秒ごとに送る。コマンドは分けられないので256文字まで。
 */
public class LongChatFeature extends Feature {
    public static LongChatFeature INSTANCE;
    public ModConfigSpec.IntValue maxLength;

    public LongChatFeature() {
        super("longer_chat", FeatureCategory.CLIENT,
                "Lets you send chat messages and commands longer than 256 characters.");
        INSTANCE = this;
    }

    @Override
    public com.eeeeeeruki.minecrafttweak.core.FeatureSide side() {
        return com.eeeeeeruki.minecrafttweak.core.FeatureSide.SERVER; // 長いチャットはサーバーにも要る
    }

    /** サーバーで動く機能なので、ほかの人のサーバーではホストの設定に合わせる。 */
    @Override
    public boolean hostControlled() {
        return true;
    }

    @Override
    protected void addOptions(ModConfigSpec.Builder builder) {
        maxLength = intOption(builder, "max_length", "Longest chat message or command (characters). The server uses its own value too.", 2048, 256, 8000);
    }

    @Override
    public void register(IEventBus modBus) {
        LongChatNetwork.register(modBus);
    }

    @Override
    public void registerClient(IEventBus modBus) {
        com.eeeeeeruki.minecrafttweak.client.feature.LongChat.register();
    }
}
