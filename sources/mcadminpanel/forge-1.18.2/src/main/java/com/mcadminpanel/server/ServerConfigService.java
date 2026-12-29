package com.mcadminpanel.server;

import com.mcadminpanel.McAdminPanel;
import com.mcadminpanel.Txt;
import com.mcadminpanel.data.PayloadLimits;
import com.mcadminpanel.config.ServerConfig;
import com.mcadminpanel.modconfig.ConfigIntrospector;
import com.mcadminpanel.network.S2CPayloads;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.fml.config.ModConfig;

/** Reads and writes SERVER-type mod configs on behalf of panel users. */
public final class ServerConfigService {
    private ServerConfigService() {
    }

    public static S2CPayloads.ServerConfigs list() {
        return new S2CPayloads.ServerConfigs(ServerConfig.ALLOW_SERVER_CONFIG_EDIT.get(),
                PayloadLimits.fit(ConfigIntrospector.collect(ModConfig.Type.SERVER), PayloadLimits.BUDGET));
    }

    public static void set(ServerPlayer actor, String fileName, List<String> path, String value) {
        if (!PermissionGuard.require(actor, true, "config:" + fileName)) return;
        // この mod 自身の設定は、パネルから権限をゆるめられないように変更を断る
        if (fileName.toLowerCase(java.util.Locale.ROOT).startsWith(McAdminPanel.MODID)) {
            AdminLog.failure(actor, Txt.translatable("mcadminpanel.config.error.own"));
            return;
        }
        if (!ServerConfig.ALLOW_SERVER_CONFIG_EDIT.get()) {
            AdminLog.failure(actor, Txt.translatable("mcadminpanel.config.error.disabled"));
            return;
        }
        ConfigIntrospector.ApplyResult result = ConfigIntrospector.apply(fileName, path, value, ModConfig.Type.SERVER);
        if (result.ok()) {
            AdminLog.success(actor, "config " + fileName + " " + String.join(".", path) + " = " + value, result.message());
            PanelWatchers.broadcast(actor.server, list());
        } else {
            AdminLog.failure(actor, result.message());
        }
    }
}
