package com.eeeeeeruki.minecrafttweak.client;

import com.eeeeeeruki.minecrafttweak.client.code.ModCodes;
import com.eeeeeeruki.minecrafttweak.client.code.VanillaCodes;
import com.eeeeeeruki.minecrafttweak.core.TextSettings;
import com.eeeeeeruki.minecrafttweak.core.Feature;
import com.eeeeeeruki.minecrafttweak.core.Features;
import net.minecraftforge.eventbus.api.bus.BusGroup;
import net.minecraftforge.client.ConfigScreenHandler;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

/** クライアントだけで動かす初期化。 */
public final class ClientSetup {
    private ClientSetup() {
    }

    public static void init(FMLJavaModLoadingContext context, BusGroup modBus) {
        for (Feature feature : Features.all()) {
            feature.registerClient(modBus);
        }
        QuarkMenuButton.register();
        TitleScreenButton.register();
        TextSettings.registerProvider(new VanillaCodes());
        TextSettings.registerProvider(ModCodes.sodium());
        TextSettings.registerProvider(ModCodes.sodiumExtra());
        context.registerExtensionPoint(ConfigScreenHandler.ConfigScreenFactory.class,
                () -> new ConfigScreenHandler.ConfigScreenFactory((mc, parent) -> new TweakConfigScreen(parent)));
    }
}
