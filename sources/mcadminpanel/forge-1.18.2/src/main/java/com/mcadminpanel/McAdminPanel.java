package com.mcadminpanel;

import com.mcadminpanel.config.ClientConfig;
import com.mcadminpanel.config.ServerConfig;
import com.mcadminpanel.network.PayloadRegistry;
import com.mcadminpanel.server.ServerEvents;
import com.mojang.logging.LogUtils;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;
import org.slf4j.Logger;

@Mod(McAdminPanel.MODID)
public final class McAdminPanel {
    public static final String MODID = "mcadminpanel";
    public static final Logger LOGGER = LogUtils.getLogger();

    public McAdminPanel() {
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();
        ModLoadingContext.get().registerConfig(ModConfig.Type.SERVER, ServerConfig.SPEC);
        ModLoadingContext.get().registerConfig(ModConfig.Type.CLIENT, ClientConfig.SPEC);

        modBus.addListener((FMLCommonSetupEvent e) -> e.enqueueWork(PayloadRegistry::register));
        ServerEvents.register(MinecraftForge.EVENT_BUS);

        if (FMLEnvironment.dist == Dist.CLIENT) {
            com.mcadminpanel.client.ClientSetup.init(modBus);
        }
    }
}
