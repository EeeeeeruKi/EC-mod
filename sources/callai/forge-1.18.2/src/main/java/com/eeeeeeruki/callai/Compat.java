package com.eeeeeeruki.callai;

import net.minecraft.Util;
import net.minecraft.network.chat.ChatType;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/** 1.18.2 用：メッセージの送り方の違いをまとめたもの */
public final class Compat {
    private Compat() {}

    public static void send(ServerPlayer player, Component message) {
        if (player != null) player.sendMessage(message, ChatType.SYSTEM, Util.NIL_UUID);
    }

    public static void broadcast(MinecraftServer server, Component message) {
        server.getPlayerList().broadcastMessage(message, ChatType.SYSTEM, Util.NIL_UUID);
    }
}
