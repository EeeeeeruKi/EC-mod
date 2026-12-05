package com.eeeeeeruki.minecrafttweak;

import com.eeeeeeruki.minecrafttweak.command.TweakCommand;
import com.eeeeeeruki.minecrafttweak.compat.QuarkCodes;
import com.eeeeeeruki.minecrafttweak.core.Feature;
import com.eeeeeeruki.minecrafttweak.core.Features;
import com.eeeeeeruki.minecrafttweak.core.TextSettings;
import com.eeeeeeruki.minecrafttweak.core.TweakConfig;
import com.eeeeeeruki.minecrafttweak.legacy.LegacyHandlers;
import com.eeeeeeruki.minecrafttweak.legacy.Net;
import com.eeeeeeruki.minecrafttweak.platform.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;
import net.minecraftforge.fml.common.event.FMLServerStartingEvent;
import net.minecraftforge.fml.common.network.NetworkCheckHandler;
import net.minecraftforge.fml.relauncher.Side;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.Map;

/**
 * minEcraft twEEk（1.12.2 版）。
 * 1.12.2 には mixin がないので、新しい版で mixin がやっていることは、Forge のイベントとリフレクションで代わりにやる（legacy/）。
 */
@Mod(modid = MinecraftTweak.MODID, name = "minEcraft twEEk", version = "@@MOD_VERSION@@",
        acceptedMinecraftVersions = "[1.12.2]",
        guiFactory = "com.eeeeeeruki.minecrafttweak.client.TweakGuiFactory")
public class MinecraftTweak {
    public static final String MODID = "minecrafttweak";
    public static final Logger LOGGER = LogManager.getLogger("minecrafttweak");

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        TweakConfig.SPEC.load(event.getModConfigurationDirectory().toPath().resolve(MODID + ".toml"));
        Net.init();
        for (Feature feature : Features.all()) {
            feature.register(IEventBus.INSTANCE);
        }
        TextSettings.registerProvider(new QuarkCodes());
        LegacyHandlers.registerCommon();
        if (event.getSide().isClient()) {
            com.eeeeeeruki.minecrafttweak.client.ClientSetup.init();
        }
        LOGGER.info("minEcraft twEEk: {} feature(s) loaded", Features.all().size());
    }

    @Mod.EventHandler
    public void serverStarting(FMLServerStartingEvent event) {
        event.registerServerCommand(new TweakCommand());
    }

    /** サーバーとクライアントのどちらかにこのmodがなくても入れるようにする。 */
    @NetworkCheckHandler
    public boolean checkRemote(Map<String, String> mods, Side side) {
        return true;
    }
}
