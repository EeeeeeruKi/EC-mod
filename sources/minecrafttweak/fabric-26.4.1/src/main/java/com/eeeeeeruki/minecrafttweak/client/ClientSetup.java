package com.eeeeeeruki.minecrafttweak.client;

import com.eeeeeeruki.minecrafttweak.client.code.ModCodes;
import com.eeeeeeruki.minecrafttweak.client.code.VanillaCodes;
import com.eeeeeeruki.minecrafttweak.core.Feature;
import com.eeeeeeruki.minecrafttweak.core.Features;
import com.eeeeeeruki.minecrafttweak.core.TextSettings;
import com.eeeeeeruki.minecrafttweak.platform.IEventBus;
import net.fabricmc.api.ClientModInitializer;

/** クライアントだけで動かす初期化（Fabric の client エントリーポイント）。設定画面は Mod Menu から開ける（ModMenuEntry）。 */
public final class ClientSetup implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        for (Feature feature : Features.all()) {
            feature.registerClient(IEventBus.INSTANCE);
        }
        QuarkMenuButton.register();
        TitleScreenButton.register();
        TextSettings.registerProvider(new VanillaCodes());
        TextSettings.registerProvider(ModCodes.sodium());
        TextSettings.registerProvider(ModCodes.sodiumExtra());
    }
}
