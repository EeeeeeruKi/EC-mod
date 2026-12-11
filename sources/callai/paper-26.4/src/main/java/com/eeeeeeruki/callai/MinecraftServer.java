package com.eeeeeeruki.callai;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executor;

/** バニラの MinecraftServer の代わり。execute はサーバーのメインスレッドで動かします */
public final class MinecraftServer implements Executor {
    private static final MinecraftServer INSTANCE = new MinecraftServer();
    private final PlayerList players = new PlayerList();

    private MinecraftServer() {}

    public static MinecraftServer get() {
        return INSTANCE;
    }

    @Override
    public void execute(Runnable task) {
        if (Bukkit.isPrimaryThread()) {
            task.run();
        } else if (CallAI.instance() != null && CallAI.instance().isEnabled()) {
            Bukkit.getScheduler().runTask(CallAI.instance(), task);
        }
    }

    public PlayerList getPlayerList() {
        return players;
    }

    /** ROOT はプラグインのフォルダ（plugins/CallAI） */
    public Path getWorldPath(LevelResource resource) {
        return CallAI.instance().getDataFolder().toPath();
    }

    public int getProfilePermissions(ServerPlayer.GameProfile profile) {
        OfflinePlayer p = Bukkit.getOfflinePlayer(profile.getId());
        return p.isOp() ? 4 : 0;
    }

    public static final class PlayerList {
        public ServerPlayer getPlayer(UUID uuid) {
            return ServerPlayer.of(Bukkit.getPlayer(uuid));
        }

        public ServerPlayer getPlayerByName(String name) {
            return ServerPlayer.of(Bukkit.getPlayerExact(name));
        }

        public List<ServerPlayer> getPlayers() {
            List<ServerPlayer> list = new ArrayList<>();
            for (Player p : Bukkit.getOnlinePlayers()) list.add(ServerPlayer.of(p));
            return list;
        }

        /** 全員（とコンソール）に見せる */
        public void broadcastSystemMessage(Component message, boolean overlay) {
            Bukkit.getServer().sendMessage(message.adv());
        }
    }
}
