package com.mcadminpanel.server;

import com.mcadminpanel.Txt;
import com.mcadminpanel.McAdminPanel;
import com.mcadminpanel.config.ServerConfig;
import com.mcadminpanel.network.S2CPayloads;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import com.mcadminpanel.network.PayloadRegistry;

/** The single place where panel permissions are decided. Client-side checks are cosmetic only. */
public final class PermissionGuard {
    private PermissionGuard() {
    }

    public static boolean canUsePanel(ServerPlayer player) {
        return player.hasPermissions(ServerConfig.REQUIRED_PERMISSION_LEVEL.get());
    }

    public static boolean canUseSensitive(ServerPlayer player) {
        return canUsePanel(player) && player.hasPermissions(ServerConfig.SENSITIVE_PERMISSION_LEVEL.get());
    }

    /** Returns true if allowed; otherwise logs the attempt and tells the player. */
    public static boolean require(ServerPlayer player, boolean sensitive, String what) {
        boolean ok = sensitive ? canUseSensitive(player) : canUsePanel(player);
        if (!ok) {
            McAdminPanel.LOGGER.warn("Denied admin panel action '{}' from {} ({}): insufficient permission level",
                    what, player.getGameProfile().getName(), player.getUUID());
            PayloadRegistry.sendToPlayer(player,
                    new S2CPayloads.Result(false, Txt.translatable("mcadminpanel.error.no_permission")));
        }
        return ok;
    }
}
