package com.eeeeeeruki.minecrafttweak;

import com.eeeeeeruki.minecrafttweak.command.TweakCommand;
import com.eeeeeeruki.minecrafttweak.compat.QuarkCodes;
import com.eeeeeeruki.minecrafttweak.core.Feature;
import com.eeeeeeruki.minecrafttweak.core.Features;
import com.eeeeeeruki.minecrafttweak.core.TextSettings;
import com.eeeeeeruki.minecrafttweak.core.TweakConfig;
import com.eeeeeeruki.minecrafttweak.platform.IEventBus;
import com.eeeeeeruki.minecrafttweak.platform.Platform;
import com.mojang.logging.LogUtils;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import org.slf4j.Logger;

/**
 * minEcraft twEEk のメインクラス（Fabric 版）。
 * Quark にない改善機能を入れる（Fabric には Quark がないので、Quark なしで動く）。
 * 機能（Feature）は core/Features.java に登録し、設定画面・テキスト・コマンドでオン/オフできる。
 */
public class MinecraftTweak implements ModInitializer {
    public static final String MODID = "minecrafttweak";
    public static final Logger LOGGER = LogUtils.getLogger();

    @Override
    public void onInitialize() {
        TweakConfig.SPEC.load(Platform.configDir().resolve(MODID + ".toml"));

        for (Feature feature : Features.all()) {
            feature.register(IEventBus.INSTANCE);
        }

        TextSettings.registerProvider(new QuarkCodes());
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> TweakCommand.register(dispatcher));

        LOGGER.info("minEcraft twEEk: {} feature(s) loaded", Features.all().size());
    }
}
