package com.mcadminpanel.server;

import com.mcadminpanel.config.ServerConfig;
import com.mcadminpanel.network.PayloadRegistry;
import com.mcadminpanel.network.S2CPayloads;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.server.ServerLifecycleHooks;

public final class ServerEvents {
    private ServerEvents() {
    }

    public static void register(IEventBus bus) {
        bus.addListener((TickEvent.ServerTickEvent e) -> {
            if (e.phase == TickEvent.Phase.END && ServerLifecycleHooks.getCurrentServer() != null) {
                PanelWatchers.tick(ServerLifecycleHooks.getCurrentServer());
            }
        });
        bus.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> PanelWatchers.remove(e.getEntity().getUUID()));
        bus.addListener((ServerStoppedEvent e) -> PanelWatchers.clear());
        bus.addListener((PlayerEvent.PlayerLoggedInEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer player) {
                PayloadRegistry.sendToPlayer(player, new S2CPayloads.Hello(
                        ServerConfig.REQUIRED_PERMISSION_LEVEL.get(), ServerConfig.SENSITIVE_PERMISSION_LEVEL.get()));
            }
        });
    }
}
