package com.eeeeeeruki.minecrafttweak;

import com.eeeeeeruki.minecrafttweak.core.Feature;
import com.eeeeeeruki.minecrafttweak.core.Features;
import com.eeeeeeruki.minecrafttweak.core.TweakConfig;
import com.eeeeeeruki.minecrafttweak.core.TextSettings;
import com.eeeeeeruki.minecrafttweak.compat.QuarkCodes;
import com.mojang.logging.LogUtils;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.bus.BusGroup;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import com.eeeeeeruki.minecrafttweak.command.TweakCommand;
import org.slf4j.Logger;

/**
 * minEcraft twEEk のメインクラス。
 * Quark にない改善機能を入れる（Quark はあれば連携する。なくても動く）。
 * 機能（Feature）は core/Features.java に登録し、設定画面・テキスト・コマンドでオン/オフできる。
 */
@Mod(MinecraftTweak.MODID)
public class MinecraftTweak {
    public static final String MODID = "minecrafttweak";
    public static final Logger LOGGER = LogUtils.getLogger();

    public MinecraftTweak(FMLJavaModLoadingContext context) {
        BusGroup modBus = context.getModBusGroup();
        TweakConfig.SPEC.load(FMLPaths.CONFIGDIR.get().resolve(MODID + ".toml"));

        for (Feature feature : Features.all()) {
            feature.register(modBus);
        }

        TextSettings.registerProvider(new QuarkCodes());
        net.minecraftforge.event.RegisterCommandsEvent.BUS.addListener((RegisterCommandsEvent e) -> TweakCommand.register(e.getDispatcher()));

        if (FMLEnvironment.dist == Dist.CLIENT) {
            com.eeeeeeruki.minecrafttweak.client.ClientSetup.init(context, modBus);
        }

        LOGGER.info("minEcraft twEEk: {} feature(s) loaded", Features.all().size());
    }
}
