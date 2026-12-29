package com.mcadminpanel.server;

import com.mcadminpanel.network.C2SPayloads;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Entry points for client → server packets. Handlers run on the server thread. */
public final class ServerHandlers {
    private ServerHandlers() {
    }

    public static void panelState(C2SPayloads.PanelState p, IPayloadContext ctx) {
        if (!(ctx.player() instanceof ServerPlayer player)) return;
        if (p.open() && !PermissionGuard.require(player, false, "open panel")) {
            PanelWatchers.remove(player.getUUID());
            return;
        }
        PanelWatchers.set(player, p.open(), p.focus());
    }

    public static void request(C2SPayloads.Request p, IPayloadContext ctx) {
        if (!(ctx.player() instanceof ServerPlayer player)) return;
        if (!PermissionGuard.require(player, false, "request " + p.kind())) return;
        switch (p.kind()) {
            case GAMERULES -> PacketDistributor.sendToPlayer(player, GameRuleService.list(player.server));
            case SERVER_CONFIGS -> PacketDistributor.sendToPlayer(player, ServerConfigService.list());
            case PLAYERS -> PacketDistributor.sendToPlayer(player, PlayerService.snapshotAll(player.server));
            case MOD_FILES -> PacketDistributor.sendToPlayer(player, ModFileService.list());
        }
    }

    public static void playerAction(C2SPayloads.PlayerAction p, IPayloadContext ctx) {
        if (ctx.player() instanceof ServerPlayer player) PlayerService.handle(player, p);
    }

    public static void setGameRule(C2SPayloads.SetGameRule p, IPayloadContext ctx) {
        if (ctx.player() instanceof ServerPlayer player) GameRuleService.set(player, p.id(), p.value());
    }

    public static void setServerConfig(C2SPayloads.SetServerConfig p, IPayloadContext ctx) {
        if (ctx.player() instanceof ServerPlayer player) ServerConfigService.set(player, p.fileName(), p.path(), p.value());
    }

    public static void setModFile(C2SPayloads.SetModFile p, IPayloadContext ctx) {
        if (ctx.player() instanceof ServerPlayer player) ModFileService.set(player, p.modId(), p.fileName(), p.path(), p.value());
    }
}
