package com.mcadminpanel.server;

import com.mcadminpanel.McAdminPanel;
import com.mcadminpanel.config.ServerConfig;
import com.mcadminpanel.network.S2CPayloads;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

/** Logs panel actions to the server log and, like vanilla commands, to other operators. */
public final class AdminLog {
    private AdminLog() {
    }

    public static void success(ServerPlayer actor, String logText, Component message) {
        McAdminPanel.LOGGER.info("[AdminPanel] {}: {}", actor.getGameProfile().getName(), logText);
        // sendSuccess with broadcast=true produces the vanilla "[Name: ...]" message for ops (respecting gamerules)
        actor.createCommandSourceStack().sendSuccess(() -> message, ServerConfig.NOTIFY_OPS.get());
        PacketDistributor.sendToPlayer(actor, new S2CPayloads.Result(true, message));
    }

    public static void failure(ServerPlayer actor, Component message) {
        PacketDistributor.sendToPlayer(actor, new S2CPayloads.Result(false, message));
    }
}
