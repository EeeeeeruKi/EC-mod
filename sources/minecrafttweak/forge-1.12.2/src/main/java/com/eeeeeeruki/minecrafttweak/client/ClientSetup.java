package com.eeeeeeruki.minecrafttweak.client;

import com.eeeeeeruki.minecrafttweak.client.code.ModCodes;
import com.eeeeeeruki.minecrafttweak.client.code.VanillaCodes;
import com.eeeeeeruki.minecrafttweak.core.Feature;
import com.eeeeeeruki.minecrafttweak.core.Features;
import com.eeeeeeruki.minecrafttweak.core.TextSettings;
import com.eeeeeeruki.minecrafttweak.legacy.ClientEvents;
import com.eeeeeeruki.minecrafttweak.platform.IEventBus;

/** クライアントだけの準備（1.12.2 版）。 */
public final class ClientSetup {
    private ClientSetup() {
    }

    public static void init() {
        ClientEvents.register();
        for (Feature feature : Features.all()) {
            feature.registerClient(IEventBus.INSTANCE);
        }
        TitleScreenButton.register();
        TextSettings.registerProvider(new VanillaCodes());
        TextSettings.registerProvider(ModCodes.sodium());
        TextSettings.registerProvider(ModCodes.sodiumExtra());
    }
}
