package com.mcadminpanel;

import com.mcadminpanel.config.ClientConfig;
import com.mcadminpanel.config.ServerConfig;
import com.mcadminpanel.network.PayloadRegistry;
import com.mcadminpanel.server.ServerEvents;
import com.mojang.logging.LogUtils;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;

@Mod(McAdminPanel.MODID)
public final class McAdminPanel {
    public static final String MODID = "mcadminpanel";
    public static final Logger LOGGER = LogUtils.getLogger();

    public McAdminPanel(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, ServerConfig.SPEC);
        container.registerConfig(ModConfig.Type.CLIENT, ClientConfig.SPEC);

        modBus.addListener(PayloadRegistry::register);
        ServerEvents.register(NeoForge.EVENT_BUS);

        if (FMLEnvironment.dist == Dist.CLIENT) {
            com.mcadminpanel.client.ClientSetup.init(modBus, container);
        }
    }
}
