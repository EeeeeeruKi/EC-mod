package com.mcadminpanel.server;

import com.mcadminpanel.config.ServerConfig;
import com.mcadminpanel.network.S2CPayloads;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

public final class ServerEvents {
    private ServerEvents() {
    }

    public static void register(IEventBus bus) {
        bus.addListener(ServerTickEvent.Post.class, e -> PanelWatchers.tick(e.getServer()));
        bus.addListener(PlayerEvent.PlayerLoggedOutEvent.class, e -> PanelWatchers.remove(e.getEntity().getUUID()));
        bus.addListener(ServerStoppedEvent.class, e -> PanelWatchers.clear());
        bus.addListener(PlayerEvent.PlayerLoggedInEvent.class, e -> {
            if (e.getEntity() instanceof ServerPlayer player && player.connection.hasChannel(S2CPayloads.Hello.TYPE)) {
                PacketDistributor.sendToPlayer(player, new S2CPayloads.Hello(
                        ServerConfig.REQUIRED_PERMISSION_LEVEL.get(), ServerConfig.SENSITIVE_PERMISSION_LEVEL.get()));
            }
        });
    }
}
