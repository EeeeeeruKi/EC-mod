package com.mcadminpanel.server;

import com.mcadminpanel.Txt;
import com.mcadminpanel.data.ConfigEntryData;
import com.mcadminpanel.data.PayloadLimits;
import com.mcadminpanel.config.ServerConfig;
import com.mcadminpanel.data.ModFileState;
import com.mcadminpanel.modconfig.ConfigIntrospector;
import com.mcadminpanel.network.S2CPayloads;
import com.mcadminpanel.popular.ModDefinitions;
import com.mcadminpanel.popular.ModFileIO;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * Reads and writes the server's own config files of the popular mods that run on servers. Only files named in the
 * definitions can be touched, and only by players with the sensitive permission level.
 */
public final class ModFileService {
    private ModFileService() {
    }

    public static S2CPayloads.ModFiles list() {
        List<ModFileState> files = new ArrayList<>();
        int budget = PayloadLimits.BUDGET;
        for (ModDefinitions.ModDef mod : ModDefinitions.all()) {
            if (!mod.side().onServer() || mod.library()) continue;
            for (ModFileState f : ModFileIO.read(mod, true)) {
                // keep the packet small enough to send; files that no longer fit are sent without entries
                List<ConfigEntryData> entries = f.entries();
                if (entries.size() > PayloadLimits.MAX_ENTRIES_PER_FILE) {
                    entries = entries.subList(0, PayloadLimits.MAX_ENTRIES_PER_FILE);
                }
                entries = PayloadLimits.fit(entries, Math.max(0, budget));
                budget -= PayloadLimits.size(entries) + 64;
                files.add(entries == f.entries() ? f
                        : new ModFileState(f.modId(), f.fileName(), f.modVersion(), f.exists(), List.copyOf(entries)));
            }
        }
        return new S2CPayloads.ModFiles(ServerConfig.ALLOW_MOD_FILE_EDIT.get(), files);
    }

    public static void set(ServerPlayer actor, String modId, String fileName, List<String> path, String value) {
        if (!PermissionGuard.require(actor, true, "modfile:" + modId + "/" + fileName)) return;
        if (!ServerConfig.ALLOW_MOD_FILE_EDIT.get()) {
            AdminLog.failure(actor, Txt.translatable("mcadminpanel.popular.error.disabled"));
            return;
        }
        Optional<ModDefinitions.ModDef> mod = ModDefinitions.get(modId);
        if (mod.isEmpty() || !mod.get().side().onServer()) {
            AdminLog.failure(actor, Txt.translatable("mcadminpanel.config.error.not_found", modId));
            return;
        }
        ModDefinitions.FileDef file = ModFileIO.fileFor(mod.get(), fileName);
        if (file != null && !file.onServer()) {
            AdminLog.failure(actor, Txt.translatable("mcadminpanel.config.error.not_found", fileName));
            return;
        }
        ConfigIntrospector.ApplyResult result = ModFileIO.apply(mod.get(), fileName, path, value);
        if (result.ok()) {
            AdminLog.success(actor, "mod file " + fileName + " " + String.join(".", path) + " = " + value, result.message());
            PanelWatchers.broadcast(actor.server, list());
        } else {
            AdminLog.failure(actor, result.message());
        }
    }
}
