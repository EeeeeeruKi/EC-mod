package com.mcadminpanel.server;

import com.mcadminpanel.network.C2SPayloads;
import net.minecraft.server.level.ServerPlayer;
import com.mcadminpanel.network.PayloadRegistry;

/** Entry points for client → server packets. Handlers run on the server thread. */
public final class ServerHandlers {
    private ServerHandlers() {
    }

    public static void panelState(C2SPayloads.PanelState p, ServerPlayer player) {
        if (p.open() && !PermissionGuard.require(player, false, "open panel")) {
            PanelWatchers.remove(player.getUUID());
            return;
        }
        PanelWatchers.set(player, p.open(), p.focus());
    }

    public static void request(C2SPayloads.Request p, ServerPlayer player) {
        if (!PermissionGuard.require(player, false, "request " + p.kind())) return;
        switch (p.kind()) {
            case GAMERULES -> PayloadRegistry.sendToPlayer(player, GameRuleService.list(player.server));
            case SERVER_CONFIGS -> PayloadRegistry.sendToPlayer(player, ServerConfigService.list());
            case PLAYERS -> PayloadRegistry.sendToPlayer(player, PlayerService.snapshotAll(player.server));
            case MOD_FILES -> PayloadRegistry.sendToPlayer(player, ModFileService.list());
        }
    }

    public static void playerAction(C2SPayloads.PlayerAction p, ServerPlayer player) {
        PlayerService.handle(player, p);
    }

    public static void setGameRule(C2SPayloads.SetGameRule p, ServerPlayer player) {
        GameRuleService.set(player, p.id(), p.value());
    }

    public static void setServerConfig(C2SPayloads.SetServerConfig p, ServerPlayer player) {
        ServerConfigService.set(player, p.fileName(), p.path(), p.value());
    }

    public static void setModFile(C2SPayloads.SetModFile p, ServerPlayer player) {
        ModFileService.set(player, p.modId(), p.fileName(), p.path(), p.value());
    }
}
