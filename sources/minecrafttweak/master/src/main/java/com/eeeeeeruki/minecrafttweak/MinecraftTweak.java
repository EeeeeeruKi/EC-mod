//#if NEO21
package com.eeeeeeruki.minecrafttweak;

import com.eeeeeeruki.minecrafttweak.core.Feature;
import com.eeeeeeruki.minecrafttweak.core.Features;
import com.eeeeeeruki.minecrafttweak.core.TweakConfig;
import com.eeeeeeruki.minecrafttweak.core.TextSettings;
import com.eeeeeeruki.minecrafttweak.compat.QuarkCodes;
import com.mojang.logging.LogUtils;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import com.eeeeeeruki.minecrafttweak.command.TweakCommand;
import org.slf4j.Logger;

/**
 * minEcraft twEEk のメインクラス。
 * Quark の前提MOD。Quark にない改善機能だけを入れる。
 * 機能（Feature）は core/Features.java に登録し、設定画面・テキスト・コマンドでオン/オフできる。
 */
@Mod(MinecraftTweak.MODID)
public class MinecraftTweak {
    public static final String MODID = "minecrafttweak";
    public static final Logger LOGGER = LogUtils.getLogger();

    public MinecraftTweak(IEventBus modBus, ModContainer container) {
        TweakConfig.SPEC.load(FMLPaths.CONFIGDIR.get().resolve(MODID + ".toml"));

        for (Feature feature : Features.all()) {
            feature.register(modBus);
        }

        TextSettings.registerProvider(new QuarkCodes());
        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent e) -> TweakCommand.register(e.getDispatcher()));

        if (FMLEnvironment.dist == Dist.CLIENT) {
            com.eeeeeeruki.minecrafttweak.client.ClientSetup.init(container, modBus);
        }

        LOGGER.info("minEcraft twEEk: {} feature(s) loaded", Features.all().size());
    }
}
//#elif FORGELIKE and MC>=12100
package com.eeeeeeruki.minecrafttweak;

import com.eeeeeeruki.minecrafttweak.core.Feature;
import com.eeeeeeruki.minecrafttweak.core.Features;
import com.eeeeeeruki.minecrafttweak.core.TweakConfig;
import com.eeeeeeruki.minecrafttweak.core.TextSettings;
import com.eeeeeeruki.minecrafttweak.compat.QuarkCodes;
import com.mojang.logging.LogUtils;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.IEventBus;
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
        IEventBus modBus = context.getModEventBus();
        TweakConfig.SPEC.load(FMLPaths.CONFIGDIR.get().resolve(MODID + ".toml"));

        for (Feature feature : Features.all()) {
            feature.register(modBus);
        }

        TextSettings.registerProvider(new QuarkCodes());
        MinecraftForge.EVENT_BUS.addListener((RegisterCommandsEvent e) -> TweakCommand.register(e.getDispatcher()));

        if (FMLEnvironment.dist == Dist.CLIENT) {
            com.eeeeeeruki.minecrafttweak.client.ClientSetup.init(context, modBus);
        }

        LOGGER.info("minEcraft twEEk: {} feature(s) loaded", Features.all().size());
    }
}
//#elif FABRIC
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
//#else
package com.eeeeeeruki.minecrafttweak;

import com.eeeeeeruki.minecrafttweak.core.Feature;
import com.eeeeeeruki.minecrafttweak.core.Features;
import com.eeeeeeruki.minecrafttweak.core.TweakConfig;
import com.eeeeeeruki.minecrafttweak.core.TextSettings;
import com.eeeeeeruki.minecrafttweak.compat.QuarkCodes;
import com.mojang.logging.LogUtils;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;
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
 * Quark の前提MOD。Quark にない改善機能だけを入れる。
 * 機能（Feature）は core/Features.java に登録し、設定画面・テキスト・コマンドでオン/オフできる。
 */
@Mod(MinecraftTweak.MODID)
public class MinecraftTweak {
    public static final String MODID = "minecrafttweak";
    public static final Logger LOGGER = LogUtils.getLogger();

    public MinecraftTweak() {
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();
        TweakConfig.SPEC.load(FMLPaths.CONFIGDIR.get().resolve(MODID + ".toml"));
        // サーバーにこのMODがなくても入れる（サーバーの一覧で「合わない」と出さない）
//#if MC<12002
        ModLoadingContext.get().registerExtensionPoint(net.minecraftforge.fml.IExtensionPoint.DisplayTest.class,
                () -> new net.minecraftforge.fml.IExtensionPoint.DisplayTest(
                        () -> net.minecraftforge.network.NetworkConstants.IGNORESERVERONLY, (remote, isServer) -> true));
//#endif

        for (Feature feature : Features.all()) {
            feature.register(modBus);
        }

        TextSettings.registerProvider(new QuarkCodes());
        MinecraftForge.EVENT_BUS.addListener((RegisterCommandsEvent e) -> TweakCommand.register(e.getDispatcher()));

        if (FMLEnvironment.dist == Dist.CLIENT) {
            com.eeeeeeruki.minecrafttweak.client.ClientSetup.init(modBus);
        }

        LOGGER.info("minEcraft twEEk: {} feature(s) loaded", Features.all().size());
    }
}
//#endif
