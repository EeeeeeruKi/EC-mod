package com.eeeeeeruki.minecrafttweak.paper;

import org.bukkit.command.Command;
import org.bukkit.entity.Player;
import org.bukkit.permissions.PermissionAttachment;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * コマンドの権限レベル（config.yml の command_level.rules。例: "gamemode=0,tp=1"）。
 * Paper ではコマンドごとの権限（permission）を、OP のレベルに合わせて付けたり外したりする。
 * 権限を持たないコマンド（ほかのプラグインで指定がないもの）は変えられない。
 */
final class CommandLevels {
    private final TweakPlugin plugin;
    private final Map<UUID, PermissionAttachment> attached = new HashMap<>();
    private final Map<UUID, String> applied = new HashMap<>();

    CommandLevels(TweakPlugin plugin) {
        this.plugin = plugin;
    }

    /** 5秒ごとと、参加・読みなおしの時に呼ぶ（OP の付け外しや設定の変更に合わせる）。 */
    void applyAll() {
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            apply(p);
        }
    }

    void apply(Player p) {
        String spec = plugin.settings.bool("command_level", "enabled", false)
                ? plugin.settings.text("command_level", "rules", "") : "";
        Map<String, Boolean> wanted = new HashMap<>();
        if (!spec.isEmpty()) {
            int level = Ops.level(p);
            for (String part : spec.split("[,、;]")) {
                String[] kv = part.split("[=＝]");
                if (kv.length != 2 || !kv[1].trim().matches("[0-4]")) {
                    continue;
                }
                String name = kv[0].trim().toLowerCase(Locale.ROOT);
                if (name.startsWith("/")) {
                    name = name.substring(1);
                }
                Command command = plugin.getServer().getCommandMap().getCommand(name);
                if (command == null) {
                    continue;
                }
                String permission = command.getPermission();
                if (permission == null || permission.isEmpty()) {
                    continue;
                }
                boolean ok = level >= Integer.parseInt(kv[1].trim());
                if (ok && (command.getName().equals("op") || command.getName().equals("deop"))) {
                    continue; // 権限を配るコマンドは、下げられない（上げるだけ）
                }
                for (String one : permission.split(";")) {
                    wanted.put(one, ok);
                }
            }
        }
        String signature = new java.util.TreeMap<>(wanted).toString();
        UUID id = p.getUniqueId();
        if (signature.equals(applied.getOrDefault(id, "{}"))) {
            return;
        }
        applied.put(id, signature);
        PermissionAttachment old = attached.remove(id);
        if (old != null) {
            p.removeAttachment(old);
        }
        if (!wanted.isEmpty()) {
            PermissionAttachment attachment = p.addAttachment(plugin);
            wanted.forEach(attachment::setPermission);
            attached.put(id, attachment);
        }
        p.updateCommands();
    }

    void forget(Player p) {
        applied.remove(p.getUniqueId());
        PermissionAttachment old = attached.remove(p.getUniqueId());
        if (old != null) {
            p.removeAttachment(old);
        }
    }
}
