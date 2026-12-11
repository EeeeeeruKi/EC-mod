package com.eeeeeeruki.callai;

import org.bukkit.Bukkit;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;

import java.util.Objects;
import java.util.UUID;

/** バニラの ServerPlayer の代わり（中身は Bukkit の Player） */
public final class ServerPlayer {
    private final Player player;

    private ServerPlayer(Player player) {
        this.player = player;
    }

    public static ServerPlayer of(Player player) {
        return player == null ? null : new ServerPlayer(player);
    }

    public Player bukkit() {
        return player;
    }

    public record GameProfile(String getName, UUID getId) {
        public String name() {
            return getName;
        }
    }

    public UUID getUUID() {
        return player.getUniqueId();
    }

    public GameProfile getGameProfile() {
        return new GameProfile(player.getName(), player.getUniqueId());
    }

    public MinecraftServer getServer() {
        return MinecraftServer.get();
    }

    public void sendSystemMessage(Component message) {
        player.sendMessage(message.adv());
    }

    /** 権限レベル（OP なら 4、そうでなければ 0） */
    public int permissionLevel() {
        return player.isOp() ? 4 : 0;
    }

    public boolean hasPermissions(int level) {
        return level <= 0 || permissionLevel() >= level || (level <= 2 && player.hasPermission("callai.admin"));
    }

    public int getBlockX() {
        return player.getLocation().getBlockX();
    }

    public int getBlockY() {
        return player.getLocation().getBlockY();
    }

    public int getBlockZ() {
        return player.getLocation().getBlockZ();
    }

    public float getHealth() {
        return (float) player.getHealth();
    }

    public float getMaxHealth() {
        AttributeInstance a = player.getAttribute(Attribute.MAX_HEALTH);
        return a == null ? 20f : (float) a.getValue();
    }

    public boolean isOnline() {
        return player.isOnline() && Bukkit.getPlayer(player.getUniqueId()) != null;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof ServerPlayer sp && sp.getUUID().equals(getUUID());
    }

    @Override
    public int hashCode() {
        return Objects.hash(getUUID());
    }
}
