package com.mcadminpanel.server;

import com.mcadminpanel.config.ServerConfig;
import com.mcadminpanel.network.S2CPayloads;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

/** Players that currently have the panel open, and which player each of them is looking at. */
public final class PanelWatchers {
    private static final Map<UUID, Optional<UUID>> WATCHERS = new ConcurrentHashMap<>();
    private static int tickCounter;

    private PanelWatchers() {
    }

    public static void set(ServerPlayer player, boolean open, Optional<UUID> focus) {
        if (open) {
            WATCHERS.put(player.getUUID(), focus);
        } else {
            WATCHERS.remove(player.getUUID());
        }
    }

    public static void remove(UUID player) {
        WATCHERS.remove(player);
    }

    public static void clear() {
        WATCHERS.clear();
    }

    public static void tick(MinecraftServer server) {
        if (WATCHERS.isEmpty()) return;
        if (++tickCounter < ServerConfig.REFRESH_INTERVAL_TICKS.get()) return;
        tickCounter = 0;

        S2CPayloads.Players players = null;
        for (Map.Entry<UUID, Optional<UUID>> e : WATCHERS.entrySet()) {
            ServerPlayer watcher = server.getPlayerList().getPlayer(e.getKey());
            if (watcher == null || !PermissionGuard.canUsePanel(watcher)) {
                WATCHERS.remove(e.getKey());
                continue;
            }
            if (players == null) players = PlayerService.snapshotAll(server);
            PacketDistributor.sendToPlayer(watcher, players);
            e.getValue().map(server.getPlayerList()::getPlayer)
                    .ifPresent(target -> PacketDistributor.sendToPlayer(watcher, PlayerService.inventoryOf(target)));
        }
    }

    /** Sends a payload to every player with the panel open (e.g. after a gamerule changed). */
    public static void broadcast(MinecraftServer server, CustomPacketPayload payload) {
        for (UUID id : List.copyOf(WATCHERS.keySet())) {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p != null && PermissionGuard.canUsePanel(p)) {
                PacketDistributor.sendToPlayer(p, payload);
            }
        }
    }
}
